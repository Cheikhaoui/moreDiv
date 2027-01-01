package com.morediv.advisor;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/**
 * What to plan: new cash for one portfolio, and whether to borrow on top of it.
 *
 * @param cash                     new money, in the portfolio's base currency
 * @param useMargin                borrow up to the target loan-to-value (needs margin on the portfolio)
 * @param targetLoanToValuePercent the loan-to-value to stay at or below; null = the profile's maximum minus
 *                                 {@link BuyPlanService#DEFAULT_SAFETY_MARGIN} points
 */
record BuyPlanRequest(
        @NotNull Long portfolioId,
        @NotNull @Positive @Digits(integer = 15, fraction = 2) BigDecimal cash,
        boolean useMargin,
        @DecimalMin("0") @DecimalMax("95") @Digits(integer = 3, fraction = 2) BigDecimal targetLoanToValuePercent) {
}
