package com.morediv.advisor;

import com.morediv.auth.CurrentUser;
import com.morediv.portfolio.PortfolioSnapshots;
import com.morediv.shared.ApiErrors;
import java.time.LocalDate;
import java.util.HashMap;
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
 * <p>Every question gets all goals of its portfolio(s), read fresh: a goal added or changed while a chat is
 * open applies to the next question of that chat too.
 */
@Service
class AdvisorService {

    /** Messages sent as context; even, so the history starts with a question. */
    static final int HISTORY = 20;

    private final PortfolioSnapshots portfolios;
    private final InvestmentGoalRepository goals;
    private final AdvisorSessionRepository sessions;
    private final AdvisorMessageRepository messages;
    private final InvestmentAdvisor advisor;
    private final TransactionTemplate tx;
    private final CurrentUser currentUser;

    AdvisorService(PortfolioSnapshots portfolios, InvestmentGoalRepository goals, AdvisorSessionRepository sessions,
                   AdvisorMessageRepository messages, InvestmentAdvisor advisor, TransactionTemplate tx,
                   CurrentUser currentUser) {
        this.portfolios = portfolios;
        this.goals = goals;
        this.sessions = sessions;
        this.messages = messages;
        this.advisor = advisor;
        this.tx = tx;
        this.currentUser = currentUser;
    }

    // ---- Portfolio assistant -------------------------------------------------------------------------------

    record Overview(boolean available, List<GoalResponse> goals, List<SessionResponse> sessions) {
    }

    @Transactional(readOnly = true)
    Overview overview(long portfolioId) {
        portfolios.requireOwned(portfolioId);
        return new Overview(advisor.available(), goalsOf(portfolioId),
                sessions.findByPortfolioIdOrderByUpdatedAtDesc(portfolioId).stream().map(SessionResponse::from).toList());
    }

    @Transactional
    GoalResponse addGoal(long portfolioId, GoalRequest r) {
        portfolios.requireOwned(portfolioId);
        return save(new InvestmentGoal(portfolioId), r);
    }

    @Transactional
    GoalResponse updateGoal(long portfolioId, long goalId, GoalRequest r) {
        portfolios.requireOwned(portfolioId);
        return save(goals.findByIdAndPortfolioId(goalId, portfolioId).orElseThrow(notFound("Goal")), r);
    }

    @Transactional
    void deleteGoal(long portfolioId, long goalId) {
        portfolios.requireOwned(portfolioId);
        goals.delete(goals.findByIdAndPortfolioId(goalId, portfolioId).orElseThrow(notFound("Goal")));
    }

    private GoalResponse save(InvestmentGoal goal, GoalRequest r) {
        goal.update(r.objective().strip(), r.targetMonthlyIncome(), r.targetDate(), r.monthlyContribution(),
                r.riskTolerance(), r.maxLoanToValuePercent(),
                r.preferences() == null || r.preferences().isBlank() ? null : r.preferences().strip());
        return GoalResponse.from(goals.saveAndFlush(goal));
    }

    /** Starts a new chat about one portfolio with its first question. */
    SessionMessages startPortfolioSession(long portfolioId, String question) {
        var conversation = tx.execute(status -> {
            var context = portfolioContext(portfolioId); // also checks ownership
            if (context.goals().isEmpty()) {
                throw ApiErrors.invalid("content", "Add a goal first, so the assistant knows what you want.");
            }
            return new InvestmentAdvisor.Conversation(List.of(context), false, List.of(), question.strip(), LocalDate.now());
        });
        return answerAndSave(conversation, null, portfolioId);
    }

    // ---- Overall assistant: all of the user's portfolios ----------------------------------------------------

    record PortfolioGoals(long portfolioId, String name, String baseCurrency, List<GoalResponse> goals) {
    }

    record OverallOverview(boolean available, List<PortfolioGoals> portfolios, List<SessionResponse> sessions) {
    }

    @Transactional(readOnly = true)
    OverallOverview overallOverview() {
        return new OverallOverview(advisor.available(),
                allContexts().stream().map(c -> new PortfolioGoals(c.portfolioId(), c.name(), c.baseCurrency(), c.goals())).toList(),
                sessions.findByUserIdAndPortfolioIdIsNullOrderByUpdatedAtDesc(currentUser.id()).stream()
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
            if (session.getPortfolioId() == null) {
                return overallConversation(history, question);
            }
            return new InvestmentAdvisor.Conversation(List.of(portfolioContext(session.getPortfolioId())), false,
                    history, question.strip(), LocalDate.now());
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

    private InvestmentAdvisor.PortfolioContext portfolioContext(long portfolioId) {
        String base = portfolios.baseCurrency(portfolioId); // also checks ownership
        return new InvestmentAdvisor.PortfolioContext(portfolioId, portfolios.snapshotName(portfolioId), base,
                goalsOf(portfolioId));
    }

    private InvestmentAdvisor.Conversation overallConversation(List<InvestmentAdvisor.Turn> history, String question) {
        var contexts = allContexts();
        if (contexts.isEmpty()) {
            throw ApiErrors.invalid("content", "Create a portfolio first.");
        }
        return new InvestmentAdvisor.Conversation(contexts, true, history, question.strip(), LocalDate.now());
    }

    private List<GoalResponse> goalsOf(long portfolioId) {
        return goals.findByPortfolioIdOrderByIdAsc(portfolioId).stream().map(GoalResponse::from).toList();
    }

    private List<InvestmentAdvisor.PortfolioContext> allContexts() {
        var refs = portfolios.list();
        var goalsById = new HashMap<Long, List<GoalResponse>>();
        goals.findByPortfolioIdInOrderByIdAsc(refs.stream().map(PortfolioSnapshots.PortfolioRef::id).toList())
                .forEach(g -> goalsById.computeIfAbsent(g.getPortfolioId(), k -> new java.util.ArrayList<>())
                        .add(GoalResponse.from(g)));
        return refs.stream()
                .map(r -> new InvestmentAdvisor.PortfolioContext(r.id(), r.name(), r.baseCurrency(),
                        goalsById.getOrDefault(r.id(), List.of())))
                .toList();
    }

    /**
     * Calls the AI outside any DB transaction, then saves the question and answer together, in the given
     * session or, when {@code sessionId} is null, in a new one (of {@code portfolioId}, null = overall).
     */
    private SessionMessages answerAndSave(InvestmentAdvisor.Conversation conversation, Long sessionId, Long portfolioId) {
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
                    new AdvisorMessage(session.getId(), AdvisorMessage.Role.ASSISTANT, answer)));
            return new SessionMessages(SessionResponse.from(session), saved.stream().map(MessageResponse::from).toList());
        });
    }

    private static Supplier<ResponseStatusException> notFound(String what) {
        return () -> new ResponseStatusException(HttpStatus.NOT_FOUND, what + " not found");
    }
}
