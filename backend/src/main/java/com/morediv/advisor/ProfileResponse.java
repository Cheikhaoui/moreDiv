package com.morediv.advisor;

import java.math.BigDecimal;
import java.time.Instant;

record ProfileResponse(
        RiskTolerance riskTolerance,
        BigDecimal maxLoanToValuePercent,
        BigDecimal monthlyContribution,
        String currency,
        String preferences,
        PortfolioLimits limits,
        Instant updatedAt) {

    static ProfileResponse from(InvestorProfile p) {
        return new ProfileResponse(p.getRiskTolerance(), p.getMaxLoanToValue(), p.getMonthlyContribution(),
                p.getCurrency(), p.getPreferences(), p.getLimits(), p.getUpdatedAt());
    }
}
