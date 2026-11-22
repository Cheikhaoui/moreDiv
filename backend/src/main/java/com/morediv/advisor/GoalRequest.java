package com.morediv.advisor;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/** The user's goals. Only the objective and risk tolerance are required. Amounts in the base currency. */
record GoalRequest(
        @NotBlank @Size(max = 1000) String objective,
        @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal targetMonthlyIncome,
        @Future LocalDate targetDate,
        @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal monthlyContribution,
        @NotNull RiskTolerance riskTolerance,
        @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal maxLoanToValuePercent,
        @Size(max = 2000) String preferences) {
}
