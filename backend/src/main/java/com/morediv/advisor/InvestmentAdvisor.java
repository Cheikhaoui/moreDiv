package com.morediv.advisor;

import java.time.LocalDate;
import java.util.List;

/** Answers one question in a conversation. Implemented with Claude; tests replace it with a mock. */
interface InvestmentAdvisor {

    /**
     * @throws AdvisorException if no answer could be produced (not configured, API down, refusal, ...)
     */
    String reply(Conversation conversation);

    /** Whether the advisor can answer at all (e.g. an API key is configured). */
    boolean available();

    /**
     * A buy plan: the AI researches with the tools and hands in a plan with {@code submit_buy_plan}.
     * {@code checker} turns it into the result, or throws {@link ToolException} to send the problem back to the
     * AI, which fixes the plan and hands it in again. The checker also gets the evidence: everything the AI was
     * given (context and tool results), to check that the figures in its text come from somewhere.
     *
     * @param conversation all portfolios, no history; the question gives the portfolio and the budget
     * @throws AdvisorException if no valid plan could be produced
     */
    <T> T planBuys(Conversation conversation, PlanChecker<T> checker);

    @FunctionalInterface
    interface PlanChecker<T> {
        T check(ToolInputs.SubmitBuyPlan plan, String evidence);
    }

    record Turn(AdvisorMessage.Role role, String content) {
    }

    /** A portfolio the conversation is about, with the goals for this portfolio alone (not the shared ones). */
    record PortfolioContext(long portfolioId, String name, String baseCurrency, List<GoalResponse> goals) {

        public PortfolioContext {
            goals = List.copyOf(goals);
        }
    }

    /**
     * @param portfolios the one portfolio of a portfolio chat, or all of the user's portfolios when {@code overall}
     * @param overall    the chat on the portfolios page, about all portfolios together
     * @param profile    how the user invests (risk, loan limit, preferences); null if not set
     * @param sharedGoals the goals for all portfolios together
     * @param history    earlier messages of the session, oldest first, starting with a USER message and alternating
     */
    record Conversation(List<PortfolioContext> portfolios, boolean overall, ProfileResponse profile,
                        List<GoalResponse> sharedGoals, List<Turn> history, String question, LocalDate today) {

        public Conversation {
            sharedGoals = List.copyOf(sharedGoals);
        }

        /** The maximum loan-to-value from the profile, or null. */
        java.math.BigDecimal maxLoanToValuePercent() {
            return profile == null ? null : profile.maxLoanToValuePercent();
        }

        /** The goals that apply to one portfolio: the shared ones and its own. */
        List<GoalResponse> goalsFor(PortfolioContext p) {
            var all = new java.util.ArrayList<>(sharedGoals);
            all.addAll(p.goals());
            return all;
        }

        /** The same conversation with another question (e.g. once the app has computed figures for it). */
        Conversation withQuestion(String newQuestion) {
            return new Conversation(portfolios, overall, profile, sharedGoals, history, newQuestion, today);
        }

        /** The portfolio of a portfolio chat. */
        PortfolioContext single() {
            return portfolios.getFirst();
        }
    }
}
