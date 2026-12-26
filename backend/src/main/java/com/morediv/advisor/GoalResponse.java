package com.morediv.advisor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** @param portfolioId null: the goal is for all portfolios together */
record GoalResponse(
        long id,
        Long portfolioId,
        String objective,
        BigDecimal targetMonthlyIncome,
        String currency,
        LocalDate targetDate,
        Instant updatedAt) {

    static GoalResponse from(InvestmentGoal g) {
        return new GoalResponse(g.getId(), g.getPortfolioId(), g.getObjective(), g.getTargetMonthlyIncome(),
                g.getCurrency(), g.getTargetDate(), g.getUpdatedAt());
    }

    boolean shared() {
        return portfolioId == null;
    }
}
