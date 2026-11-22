package com.morediv.portfolio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

record MarginLoanResponse(
        long id,
        LocalDate asOf,
        BigDecimal amount,
        String currency,
        BigDecimal annualRate,
        BigDecimal estimatedAnnualInterest,
        String note) {

    static MarginLoanResponse from(MarginLoan m) {
        return new MarginLoanResponse(m.getId(), m.getAsOf(), m.getAmount(), m.getCurrency(), m.getAnnualRate(),
                MarginCalculator.estimatedAnnualInterest(m.getAmount(), m.getAnnualRate()), m.getNote());
    }

    /** {@code current} is the newest entry, or null when nothing was recorded yet. */
    record Overview(MarginLoanResponse current, List<MarginLoanResponse> history) {
    }
}
