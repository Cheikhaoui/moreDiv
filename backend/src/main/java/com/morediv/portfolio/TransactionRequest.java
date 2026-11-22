package com.morediv.portfolio;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Which fields are needed depends on {@code type}; the service checks that and reports field errors.
 * <ul>
 *   <li>BUY / SELL: holdingId, quantity, price, optional fee. Currency is the holding's; for a GBP holding
 *       the price may be given in pence with priceCurrency "GBX". The fee is always in the holding's currency.</li>
 *   <li>DEPOSIT / WITHDRAWAL / FEE / MARGIN_INTEREST: a positive amount (the sign comes from the type),
 *       optional currency (defaults to the portfolio's base currency).</li>
 * </ul>
 * Digits limits match the numeric(20,8) and numeric(19,4) columns.
 */
record TransactionRequest(
        @NotNull TransactionType type,
        @NotNull @PastOrPresent LocalDate tradeDate,
        Long holdingId,
        @Positive @Digits(integer = 12, fraction = 8) BigDecimal quantity,
        @PositiveOrZero @Digits(integer = 12, fraction = 8) BigDecimal price,
        @PositiveOrZero @Digits(integer = 15, fraction = 4) BigDecimal fee,
        @Positive @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter ISO currency code, e.g. EUR") String currency,
        @Positive @Digits(integer = 10, fraction = 10) BigDecimal fxRate,
        @Size(max = 500) String note,
        // Unit of `price` when it differs from the holding's currency: "GBX" = pence for a GBP holding.
        @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter currency code, e.g. GBX") String priceCurrency) {
}
