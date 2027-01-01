package com.morediv.advisor;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/**
 * Diversification limits from the investor profile, each a percentage of all portfolios together; null = no
 * limit. Enforced in Java on every buy plan ({@link BuyPlanCalculator}); the AI is told about them too.
 *
 * @param maxStockPercent          one company's stock
 * @param maxFundPercent           one ETF or other fund
 * @param maxHighYieldStockPercent one high-yield stock (REIT, or a yield at or above highYieldFromPercent)
 * @param maxHighYieldPercent      all high-yield holdings together, funds included
 * @param maxStockYieldPercent     never buy a single stock yielding more than this
 * @param highYieldFromPercent     the yield from which a holding counts as high-yield
 * @param maxCurrencyPercent       any one currency other than the main one
 */
record PortfolioLimits(
        @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal maxStockPercent,
        @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal maxFundPercent,
        @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal maxHighYieldStockPercent,
        @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal maxHighYieldPercent,
        @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal maxStockYieldPercent,
        @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal highYieldFromPercent,
        @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal maxCurrencyPercent) {

    static final PortfolioLimits NONE = new PortfolioLimits(null, null, null, null, null, null, null);

    boolean any() {
        return !equals(NONE);
    }
}
