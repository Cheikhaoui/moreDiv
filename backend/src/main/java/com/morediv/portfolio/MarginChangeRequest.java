package com.morediv.portfolio;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Borrow more or repay part of the loan; the server computes the new balance from the latest entry.
 *
 * @param annualRate new rate in percent; null keeps the latest rate (required for the very first borrow)
 */
record MarginChangeRequest(
        @NotNull @PastOrPresent LocalDate asOf,
        @NotNull MarginCalculator.LoanChange type,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 4) BigDecimal annualRate,
        @Size(max = 500) String note) {
}
