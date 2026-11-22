package com.morediv.advisor;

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

    AdvisorService(PortfolioSnapshots portfolios, InvestmentGoalRepository goals, AdvisorMessageRepository messages,
                   InvestmentAdvisor advisor, TransactionTemplate tx) {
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
            var history = messages.findTop20ByPortfolioIdOrderByIdDesc(portfolioId).reversed().stream()
                    .map(m -> new InvestmentAdvisor.Turn(m.getRole(), m.getContent()))
                    .toList();
            return new InvestmentAdvisor.Conversation(portfolioId, portfolios.snapshotName(portfolioId), base, goal,
                    history, question.strip(), LocalDate.now());
        });

        String answer = advisor.reply(conversation);

        return tx.execute(status -> messages.saveAllAndFlush(List.of(
                        new AdvisorMessage(portfolioId, AdvisorMessage.Role.USER, conversation.question()),
                        new AdvisorMessage(portfolioId, AdvisorMessage.Role.ASSISTANT, answer)))
                .stream().map(MessageResponse::from).toList());
    }

    @Transactional
    void clear(long portfolioId) {
        portfolios.requireOwned(portfolioId);
        messages.deleteByPortfolio(portfolioId);
    }
}
