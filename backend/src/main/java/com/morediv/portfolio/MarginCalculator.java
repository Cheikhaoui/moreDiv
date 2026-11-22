package com.morediv.portfolio;

import java.math.BigDecimal;

/** Margin math as pure, unit-tested functions (the AI advisor will call these, never compute itself). */
final class MarginCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private MarginCalculator() {
    }

    /** Interest for one year at a constant balance: amount x rate% / 100, rounded to money scale. */
    static BigDecimal estimatedAnnualInterest(BigDecimal amount, BigDecimal annualRatePercent) {
        return LedgerCalculator.money(amount.multiply(annualRatePercent).divide(HUNDRED));
    }
}
