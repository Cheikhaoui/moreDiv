package com.morediv.marketdata;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Latest known price. For a closed market this is the last close.
 *
 * @param currency   ISO code as reported by the provider; note "GBp" = British pence on London listings
 * @param marketTime when the price was set
 * @param instrumentType as reported by the provider: EQUITY, ETF, MUTUALFUND, ...; null if unknown
 */
public record Quote(
        String symbol,
        String name,
        BigDecimal price,
        String currency,
        String exchange,
        String exchangeName,
        Instant marketTime,
        String instrumentType) {

    public Quote(String symbol, String name, BigDecimal price, String currency, String exchange, String exchangeName,
                 Instant marketTime) {
        this(symbol, name, price, currency, exchange, exchangeName, marketTime, null);
    }

    /** An ETF or other fund (by the provider's type), rather than a single company's stock. */
    public boolean fund() {
        return "ETF".equals(instrumentType) || "MUTUALFUND".equals(instrumentType);
    }
}
