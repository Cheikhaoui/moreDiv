package com.morediv.portfolio;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** The rows the user confirmed after the preview. Saved all together or not at all. */
record ImportRequest(@NotEmpty @Size(max = 1000) List<@Valid @NotNull Row> rows) {

    /**
     * @param holdingId     existing holding; null = find by symbol + currency, or create it
     * @param priceCurrency "GBX" for a price in pence (GBP holdings); null = {@code currency}
     */
    record Row(
            @NotNull @PastOrPresent LocalDate tradeDate,
            @NotNull TransactionType type,
            Long holdingId,
            @NotBlank @Size(max = 20) String symbol,
            @Size(max = 200) String name,
            @Pattern(regexp = "|[A-Za-z]{2}[A-Za-z0-9]{9}[0-9]", message = "must be a 12-character ISIN") String isin,
            @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter ISO currency code, e.g. USD") String currency,
            @NotNull @Positive @Digits(integer = 12, fraction = 8, message = "use at most 8 decimals") BigDecimal quantity,
            @NotNull @PositiveOrZero @Digits(integer = 12, fraction = 8, message = "use at most 8 decimals") BigDecimal price,
            @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter currency code, e.g. GBX") String priceCurrency,
            @PositiveOrZero @Digits(integer = 15, fraction = 4, message = "use at most 4 decimals") BigDecimal fee) {
    }
}
