package com.morediv.portfolio;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Market value and unrealized gain of a position. Pure, unit-tested; never done in the browser or by the LLM. */
final class ValuationCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private ValuationCalculator() {
    }

    /**
     * @param marketValue           quantity x price
     * @param unrealizedGain        marketValue - costBasis (negative = loss)
     * @param unrealizedGainPercent gain as % of cost basis, 2 decimals; null when cost basis is 0 (e.g. free shares)
     */
    record Valuation(BigDecimal marketValue, BigDecimal unrealizedGain, BigDecimal unrealizedGainPercent) {
    }

    static Valuation value(BigDecimal quantity, BigDecimal costBasis, BigDecimal price) {
        BigDecimal marketValue = LedgerCalculator.money(quantity.multiply(price));
        BigDecimal gain = LedgerCalculator.money(marketValue.subtract(costBasis));
        BigDecimal percent = costBasis.signum() == 0
                ? null
                : gain.multiply(HUNDRED).divide(costBasis, 2, RoundingMode.HALF_EVEN);
        return new Valuation(marketValue, gain, percent);
    }

    /** {@code part} as a percentage of {@code total}, 2 decimals; null when the total is 0 or less. */
    static BigDecimal weightPercent(BigDecimal part, BigDecimal total) {
        if (total == null || total.signum() <= 0) {
            return null;
        }
        return part.multiply(HUNDRED).divide(total, 2, RoundingMode.HALF_EVEN);
    }
}
