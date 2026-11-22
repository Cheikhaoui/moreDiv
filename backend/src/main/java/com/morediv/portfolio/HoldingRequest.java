package com.morediv.portfolio;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Creates a holding, optionally together with its first purchase (saved atomically as a BUY). */
record HoldingRequest(
        @NotBlank @Size(max = 20) String symbol,
        @Size(max = 20) String exchange,
        @Pattern(regexp = "|[A-Za-z]{2}[A-Za-z0-9]{9}[0-9]", message = "must be a 12-character ISIN, e.g. US1912161007") String isin,
        @Size(max = 200) String name,
        @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter ISO currency code, e.g. USD") String currency,
        AssetType assetType,
        // @Valid cascades validation into the nested record; its errors are reported as "initialBuy.quantity" etc.
        @Valid InitialBuy initialBuy) {

    record InitialBuy(
            @NotNull @PastOrPresent LocalDate tradeDate,
            @NotNull @Positive @Digits(integer = 12, fraction = 8) BigDecimal quantity,
            @NotNull @PositiveOrZero @Digits(integer = 12, fraction = 8) BigDecimal price,
            @PositiveOrZero @Digits(integer = 15, fraction = 4) BigDecimal fee,
            /** "GBX" when the price is in pence for a GBP holding; null = holding currency. */
            @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter currency code, e.g. GBX") String priceCurrency) {
    }
}
