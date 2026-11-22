package com.morediv.portfolio;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Current value of one open holding. Money fields are in {@code currency} (the holding's) and null unless status is OK.
 *
 * @param status OK; UNAVAILABLE (provider down / rate-limited); UNKNOWN_SYMBOL (provider doesn't know it);
 *               CURRENCY_MISMATCH (symbol points to a listing in another currency, e.g. the US one)
 */
record HoldingValuationResponse(
        long holdingId,
        String currency,
        Status status,
        BigDecimal price,
        Instant priceTime,
        BigDecimal marketValue,
        BigDecimal unrealizedGain,
        BigDecimal unrealizedGainPercent,
        String message) {

    enum Status { OK, UNAVAILABLE, UNKNOWN_SYMBOL, CURRENCY_MISMATCH }

    static HoldingValuationResponse ok(long holdingId, String currency, BigDecimal price, Instant priceTime, ValuationCalculator.Valuation v) {
        return new HoldingValuationResponse(holdingId, currency, Status.OK, price, priceTime,
                v.marketValue(), v.unrealizedGain(), v.unrealizedGainPercent(), null);
    }

    static HoldingValuationResponse failed(long holdingId, String currency, Status status, String message) {
        return new HoldingValuationResponse(holdingId, currency, status, null, null, null, null, null, message);
    }
}
