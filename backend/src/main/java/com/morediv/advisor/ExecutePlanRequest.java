package com.morediv.advisor;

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

/** Stocks of a saved plan the user bought or skipped; the others stay to do. */
record ExecutePlanRequest(@NotEmpty @Size(max = 10) List<@Valid @NotNull Step> steps) {

    enum Action { BUY, SKIP }

    /**
     * A BUY needs the date, shares and price the user really got; a SKIP needs none.
     *
     * @param price         one share, in the plan's currency for the stock unless {@code priceCurrency} says
     * @param priceCurrency "GBX" when the price is in pence for a London stock; null = the stock's currency
     */
    record Step(@NotBlank @Size(max = 20) String symbol,
                @NotNull Action action,
                @PastOrPresent LocalDate tradeDate,
                @Positive @Digits(integer = 12, fraction = 8) BigDecimal shares,
                @PositiveOrZero @Digits(integer = 12, fraction = 8) BigDecimal price,
                @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter currency code, e.g. GBX") String priceCurrency) {
    }
}
