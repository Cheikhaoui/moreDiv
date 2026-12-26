package com.morediv.advisor;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A goal. Only the objective and the currency are required.
 *
 * @param portfolioId null: the goal is for all portfolios together
 * @param currency    of targetMonthlyIncome, e.g. "EUR"
 */
record GoalRequest(
        Long portfolioId,
        @NotBlank @Size(max = 1000) String objective,
        @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal targetMonthlyIncome,
        @NotBlank @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter currency code such as EUR") String currency,
        @Future LocalDate targetDate) {
}
