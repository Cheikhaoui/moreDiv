package com.morediv.advisor;

import com.morediv.auth.CurrentUser;
import com.morediv.portfolio.PortfolioSnapshots;
import com.morediv.shared.ApiErrors;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Goals and chat. Sending a question is deliberately not @Transactional: the AI call takes seconds to a
 * minute and must not hold a DB connection. The question and the answer are saved together afterwards,
 * so a failed call leaves no unanswered question behind.
 */
@Service
class AdvisorService {

    /** Messages sent as context; even, so the history starts with a question. */
    static final int HISTORY = 20;

    private final PortfolioSnapshots portfolios;
    private final InvestmentGoalRepository goals;
    private final AdvisorMessageRepository messages;
    private final InvestmentAdvisor advisor;
    private final TransactionTemplate tx;
    private final CurrentUser currentUser;

    AdvisorService(PortfolioSnapshots portfolios, InvestmentGoalRepository goals, AdvisorMessageRepository messages,
                   InvestmentAdvisor advisor, TransactionTemplate tx, CurrentUser currentUser) {
        this.currentUser = currentUser;
        this.portfolios = portfolios;
        this.goals = goals;
        this.messages = messages;
        this.advisor = advisor;
        this.tx = tx;
    }

    record Overview(boolean available, GoalResponse goals, List<MessageResponse> messages) {
    }

    @Transactional(readOnly = true)
    Overview overview(long portfolioId) {
        portfolios.requireOwned(portfolioId);
        return new Overview(advisor.available(),
                goals.findByPortfolioId(portfolioId).map(GoalResponse::from).orElse(null),
                messages.findByPortfolioIdOrderByIdAsc(portfolioId).stream().map(MessageResponse::from).toList());
    }

    @Transactional
    GoalResponse saveGoals(long portfolioId, GoalRequest r) {
        portfolios.requireOwned(portfolioId);
        var goal = goals.findByPortfolioId(portfolioId).orElseGet(() -> new InvestmentGoal(portfolioId));
        goal.update(r.objective().strip(), r.targetMonthlyIncome(), r.targetDate(), r.monthlyContribution(),
                r.riskTolerance(), r.maxLoanToValuePercent(),
                r.preferences() == null || r.preferences().isBlank() ? null : r.preferences().strip());
        return GoalResponse.from(goals.saveAndFlush(goal));
    }

    /** The question and the answer, as saved. */
    List<MessageResponse> ask(long portfolioId, String question) {
        var conversation = tx.execute(status -> {
            String base = portfolios.baseCurrency(portfolioId); // also checks ownership
            var goal = goals.findByPortfolioId(portfolioId).map(GoalResponse::from)
                    .orElseThrow(() -> ApiErrors.invalid("content", "Set your goals first, so the assistant knows what you want."));
            var history = turns(messages.findTop20ByPortfolioIdOrderByIdDesc(portfolioId));
            var context = new InvestmentAdvisor.PortfolioContext(portfolioId, portfolios.snapshotName(portfolioId), base, goal);
            return new InvestmentAdvisor.Conversation(List.of(context), false, history, question.strip(), LocalDate.now());
        });
        return answerAndSave(conversation, portfolioId);
    }

    // ---- Overall chat: all of the user's portfolios -------------------------------------------------------

    record PortfolioGoals(long portfolioId, String name, String baseCurrency, GoalResponse goals) {
    }

    record OverallOverview(boolean available, List<PortfolioGoals> portfolios, List<MessageResponse> messages) {
    }

    @Transactional(readOnly = true)
    OverallOverview overallOverview() {
        var contexts = contexts();
        return new OverallOverview(advisor.available(),
                contexts.stream().map(c -> new PortfolioGoals(c.portfolioId(), c.name(), c.baseCurrency(), c.goals())).toList(),
                messages.findByUserIdAndPortfolioIdIsNullOrderByIdAsc(currentUser.id()).stream()
                        .map(MessageResponse::from).toList());
    }

    List<MessageResponse> askOverall(String question) {
        var conversation = tx.execute(status -> {
            var contexts = contexts();
            if (contexts.isEmpty()) {
                throw ApiErrors.invalid("content", "Create a portfolio first.");
            }
            var history = turns(messages.findTop20ByUserIdAndPortfolioIdIsNullOrderByIdDesc(currentUser.id()));
            return new InvestmentAdvisor.Conversation(contexts, true, history, question.strip(), LocalDate.now());
        });
        return answerAndSave(conversation, null);
    }

    @Transactional
    void clearOverall() {
        messages.deleteOverall(currentUser.id());
    }

    private List<InvestmentAdvisor.PortfolioContext> contexts() {
        var refs = portfolios.list();
        var goalsById = new java.util.HashMap<Long, GoalResponse>();
        goals.findByPortfolioIdIn(refs.stream().map(PortfolioSnapshots.PortfolioRef::id).toList())
                .forEach(g -> goalsById.put(g.getPortfolioId(), GoalResponse.from(g)));
        return refs.stream()
                .map(r -> new InvestmentAdvisor.PortfolioContext(r.id(), r.name(), r.baseCurrency(), goalsById.get(r.id())))
                .toList();
    }

    private static List<InvestmentAdvisor.Turn> turns(List<AdvisorMessage> newestFirst) {
        return newestFirst.reversed().stream().map(m -> new InvestmentAdvisor.Turn(m.getRole(), m.getContent())).toList();
    }

    /** Calls the AI outside any DB transaction, then saves the question and answer together. */
    private List<MessageResponse> answerAndSave(InvestmentAdvisor.Conversation conversation, Long portfolioId) {
        String answer = advisor.reply(conversation);
        long userId = currentUser.id();
        return tx.execute(status -> messages.saveAllAndFlush(List.of(
                        new AdvisorMessage(userId, portfolioId, AdvisorMessage.Role.USER, conversation.question()),
                        new AdvisorMessage(userId, portfolioId, AdvisorMessage.Role.ASSISTANT, answer)))
                .stream().map(MessageResponse::from).toList());
    }

    @Transactional
    void clear(long portfolioId) {
        portfolios.requireOwned(portfolioId);
        messages.deleteByPortfolio(portfolioId);
    }
}
