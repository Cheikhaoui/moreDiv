package com.morediv.advisor;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * @param currency of monthlyContribution, e.g. "EUR"
 * @param limits   diversification limits; null = none
 */
record ProfileRequest(
        @NotNull RiskTolerance riskTolerance,
        @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal maxLoanToValuePercent,
        @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal monthlyContribution,
        @NotBlank @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter currency code such as EUR") String currency,
        @Size(max = 2000) String preferences,
        @Valid PortfolioLimits limits) {
}
