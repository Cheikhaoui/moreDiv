package com.morediv.marketdata;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Latest known price. For a closed market this is the last close.
 *
 * @param currency   ISO code as reported by the provider; note "GBp" = British pence on London listings
 * @param marketTime when the price was set
 */
public record Quote(
        String symbol,
        String name,
        BigDecimal price,
        String currency,
        String exchange,
        String exchangeName,
        Instant marketTime) {
}
