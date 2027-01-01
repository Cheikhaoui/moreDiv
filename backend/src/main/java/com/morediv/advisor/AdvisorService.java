package com.morediv.advisor;

import com.morediv.ai.AiModelChoice;
import com.morediv.auth.CurrentUser;
import com.morediv.portfolio.PortfolioSnapshots;
import com.morediv.shared.ApiErrors;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Goals and chat sessions. Sending a question is deliberately not @Transactional: the AI call takes seconds
 * to a minute and must not hold a DB connection. A new session, the question and the answer are saved
 * together afterwards, so a failed call leaves no unanswered question or empty session behind.
 *
 * <p>Goals are the user's: for all portfolios together (no portfolio) or for one portfolio. Every question
 * gets the investor profile and every goal that applies, read fresh: a goal added or changed while a chat is
 * open applies to the next question of that chat too.
 */
@Service
class AdvisorService {

    /** Messages sent as context; even, so the history starts with a question. */
    static final int HISTORY = 20;

    private final PortfolioSnapshots portfolios;
    private final InvestmentGoalRepository goals;
    private final InvestorProfileRepository profiles;
    private final AdvisorSessionRepository sessions;
    private final AdvisorMessageRepository messages;
    private final InvestmentAdvisor advisor;
    private final TransactionTemplate tx;
    private final CurrentUser currentUser;

    private final AiModelChoice modelChoice;

    AdvisorService(PortfolioSnapshots portfolios, InvestmentGoalRepository goals, InvestorProfileRepository profiles,
                   AdvisorSessionRepository sessions, AdvisorMessageRepository messages, InvestmentAdvisor advisor,
                   TransactionTemplate tx, CurrentUser currentUser, AiModelChoice modelChoice) {
        this.portfolios = portfolios;
        this.goals = goals;
        this.profiles = profiles;
        this.sessions = sessions;
        this.messages = messages;
        this.advisor = advisor;
        this.tx = tx;
        this.currentUser = currentUser;
        this.modelChoice = modelChoice;
    }

    // ---- Investor profile and goals ------------------------------------------------------------------------

    @Transactional
    ProfileResponse saveProfile(ProfileRequest r) {
        long userId = currentUser.id();
        var profile = profiles.findByUserId(userId).orElseGet(() -> new InvestorProfile(userId));
        profile.update(r.riskTolerance(), r.maxLoanToValuePercent(), r.monthlyContribution(), r.currency(),
                r.preferences() == null || r.preferences().isBlank() ? null : r.preferences().strip(), r.limits());
        return ProfileResponse.from(profiles.saveAndFlush(profile));
    }

    @Transactional
    GoalResponse addGoal(GoalRequest r) {
        return save(new InvestmentGoal(currentUser.id()), r);
    }

    @Transactional
    GoalResponse updateGoal(long goalId, GoalRequest r) {
        return save(ownGoal(goalId), r);
    }

    @Transactional
    void deleteGoal(long goalId) {
        goals.delete(ownGoal(goalId));
    }

    private InvestmentGoal ownGoal(long goalId) {
        return goals.findByIdAndUserId(goalId, currentUser.id()).orElseThrow(notFound("Goal"));
    }

    private GoalResponse save(InvestmentGoal goal, GoalRequest r) {
        if (r.portfolioId() != null) {
            portfolios.requireOwned(r.portfolioId());
        }
        goal.update(r.portfolioId(), r.objective().strip(), r.targetMonthlyIncome(), r.currency(), r.targetDate());
        return GoalResponse.from(goals.saveAndFlush(goal));
    }

    private ProfileResponse profile() {
        return profiles.findByUserId(currentUser.id()).map(ProfileResponse::from).orElse(null);
    }

    // ---- Portfolio assistant -------------------------------------------------------------------------------

    /** @param goals the goals that apply to this portfolio: those for all portfolios first, then its own */
    record Overview(boolean available, ProfileResponse profile, List<GoalResponse> goals, List<SessionResponse> sessions) {
    }

    @Transactional(readOnly = true)
    Overview overview(long portfolioId) {
        portfolios.requireOwned(portfolioId);
        return new Overview(advisor.available(), profile(), applyingTo(portfolioId),
                sessions.findByPortfolioIdOrderByUpdatedAtDesc(portfolioId).stream().map(SessionResponse::from).toList());
    }

    /** Starts a new chat about one portfolio with its first question. */
    SessionMessages startPortfolioSession(long portfolioId, String question) {
        var conversation = tx.execute(status -> {
            var c = portfolioConversation(portfolioId, List.of(), question); // also checks ownership
            if (c.sharedGoals().isEmpty() && c.single().goals().isEmpty()) {
                throw ApiErrors.invalid("content", "Add a goal first, so the assistant knows what you want.");
            }
            return c;
        });
        return answerAndSave(conversation, null, portfolioId);
    }

    // ---- Overall assistant: all of the user's portfolios ----------------------------------------------------

    /** @param goals all of the user's goals, oldest first */
    record OverallOverview(boolean available, ProfileResponse profile, List<GoalResponse> goals,
                           List<PortfolioSnapshots.PortfolioRef> portfolios, List<SessionResponse> sessions) {
    }

    @Transactional(readOnly = true)
    OverallOverview overallOverview() {
        long userId = currentUser.id();
        return new OverallOverview(advisor.available(), profile(),
                goals.findByUserIdOrderByIdAsc(userId).stream().map(GoalResponse::from).toList(),
                portfolios.list(),
                sessions.findByUserIdAndPortfolioIdIsNullOrderByUpdatedAtDesc(userId).stream()
                        .map(SessionResponse::from).toList());
    }

    /** Starts a new chat about all portfolios with its first question. */
    SessionMessages startOverallSession(String question) {
        var conversation = tx.execute(status -> overallConversation(List.of(), question));
        return answerAndSave(conversation, null, null);
    }

    // ---- Sessions (both kinds) ----------------------------------------------------------------------------

    @Transactional(readOnly = true)
    SessionMessages session(long sessionId) {
        var session = ownSession(sessionId);
        return new SessionMessages(SessionResponse.from(session),
                messages.findBySessionIdOrderByIdAsc(sessionId).stream().map(MessageResponse::from).toList());
    }

    /** A follow-up question in an existing chat: the last {@value #HISTORY} messages go along as context. */
    SessionMessages ask(long sessionId, String question) {
        var conversation = tx.execute(status -> {
            var session = ownSession(sessionId);
            var history = messages.findTop20BySessionIdOrderByIdDesc(sessionId).reversed().stream()
                    .map(m -> new InvestmentAdvisor.Turn(m.getRole(), m.getContent())).toList();
            return session.getPortfolioId() == null
                    ? overallConversation(history, question)
                    : portfolioConversation(session.getPortfolioId(), history, question);
        });
        return answerAndSave(conversation, sessionId, null);
    }

    @Transactional
    void deleteSession(long sessionId) {
        sessions.delete(ownSession(sessionId)); // its messages go with it (ON DELETE CASCADE)
    }

    // ---- helpers ------------------------------------------------------------------------------------------

    private AdvisorSession ownSession(long sessionId) {
        return sessions.findByIdAndUserId(sessionId, currentUser.id()).orElseThrow(notFound("Chat"));
    }

    private InvestmentAdvisor.Conversation portfolioConversation(long portfolioId, List<InvestmentAdvisor.Turn> history,
                                                              String question) {
        String base = portfolios.baseCurrency(portfolioId); // also checks ownership
        var applying = applyingTo(portfolioId);
        var context = new InvestmentAdvisor.PortfolioContext(portfolioId, portfolios.snapshotName(portfolioId), base,
                applying.stream().filter(g -> !g.shared()).toList());
        return new InvestmentAdvisor.Conversation(List.of(context), false, profile(),
                applying.stream().filter(GoalResponse::shared).toList(), history, question.strip(), LocalDate.now());
    }

    /** All portfolios, every goal and the profile, read fresh; also used by the buy plan. */
    InvestmentAdvisor.Conversation overallConversation(List<InvestmentAdvisor.Turn> history, String question) {
        var refs = portfolios.list();
        if (refs.isEmpty()) {
            throw ApiErrors.invalid("content", "Create a portfolio first.");
        }
        var all = goals.findByUserIdOrderByIdAsc(currentUser.id()).stream().map(GoalResponse::from).toList();
        var contexts = refs.stream()
                .map(r -> new InvestmentAdvisor.PortfolioContext(r.id(), r.name(), r.baseCurrency(),
                        all.stream().filter(g -> Long.valueOf(r.id()).equals(g.portfolioId())).toList()))
                .toList();
        return new InvestmentAdvisor.Conversation(contexts, true, profile(),
                all.stream().filter(GoalResponse::shared).toList(), history, question.strip(), LocalDate.now());
    }

    /** Shared goals first, then the portfolio's own, each oldest first. */
    private List<GoalResponse> applyingTo(long portfolioId) {
        var applying = goals.findApplyingTo(currentUser.id(), portfolioId).stream().map(GoalResponse::from).toList();
        return java.util.stream.Stream.concat(applying.stream().filter(GoalResponse::shared),
                applying.stream().filter(g -> !g.shared())).toList();
    }

    /**
     * Calls the AI outside any DB transaction, then saves the question and answer together, in the given
     * session or, when {@code sessionId} is null, in a new one (of {@code portfolioId}, null = overall).
     */
    private SessionMessages answerAndSave(InvestmentAdvisor.Conversation conversation, Long sessionId, Long portfolioId) {
        String model = modelChoice.current().displayName(); // read first: an unknown option fails before the paid call
        String answer = advisor.reply(conversation);
        long userId = currentUser.id();
        return tx.execute(status -> {
            AdvisorSession session = sessionId == null
                    ? new AdvisorSession(userId, portfolioId, conversation.question())
                    // Deleted while the AI was answering: nothing to add the answer to.
                    : sessions.findByIdAndUserId(sessionId, userId).orElseThrow(notFound("Chat"));
            session.touch();
            session = sessions.saveAndFlush(session);
            var saved = messages.saveAllAndFlush(List.of(
                    new AdvisorMessage(session.getId(), AdvisorMessage.Role.USER, conversation.question()),
                    new AdvisorMessage(session.getId(), AdvisorMessage.Role.ASSISTANT, answer, model)));
            return new SessionMessages(SessionResponse.from(session), saved.stream().map(MessageResponse::from).toList());
        });
    }

    private static Supplier<ResponseStatusException> notFound(String what) {
        return () -> new ResponseStatusException(HttpStatus.NOT_FOUND, what + " not found");
    }
}
