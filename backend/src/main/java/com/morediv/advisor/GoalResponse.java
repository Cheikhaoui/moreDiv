package com.morediv.advisor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

record GoalResponse(
        String objective,
        BigDecimal targetMonthlyIncome,
        LocalDate targetDate,
        BigDecimal monthlyContribution,
        RiskTolerance riskTolerance,
        BigDecimal maxLoanToValuePercent,
        String preferences,
        Instant updatedAt) {

    static GoalResponse from(InvestmentGoal g) {
        return new GoalResponse(g.getObjective(), g.getTargetMonthlyIncome(), g.getTargetDate(),
                g.getMonthlyContribution(), g.getRiskTolerance(), g.getMaxLoanToValue(), g.getPreferences(),
                g.getUpdatedAt());
    }
}
