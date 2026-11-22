package com.morediv.portfolio;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Current value of one open holding. Money fields are in {@code currency} (the holding's) and null unless status is OK.
 *
 * @param status             OK; UNAVAILABLE (provider down / rate-limited); UNKNOWN_SYMBOL (provider doesn't know it);
 *                           CURRENCY_MISMATCH (symbol points to a listing in another currency, e.g. the US one)
 * @param dividendsReceived  gross dividends for the shares held at each ex-date since the first buy; null when
 *                           the dividend history could not be loaded (the price may still be OK)
 * @param valuePlusDividends marketValue + dividendsReceived
 * @param totalReturn        unrealizedGain + dividendsReceived
 * @param dividends          the individual payments, newest first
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
        BigDecimal dividendsReceived,
        BigDecimal valuePlusDividends,
        BigDecimal totalReturn,
        BigDecimal totalReturnPercent,
        List<DividendCalculator.Payment> dividends,
        String message) {

    enum Status { OK, UNAVAILABLE, UNKNOWN_SYMBOL, CURRENCY_MISMATCH }

    /** @param received null when the dividend history is unavailable */
    static HoldingValuationResponse ok(long holdingId, String currency, BigDecimal price, Instant priceTime,
                                       ValuationCalculator.Valuation v, BigDecimal costBasis,
                                       DividendCalculator.Received received) {
        if (received == null) {
            return new HoldingValuationResponse(holdingId, currency, Status.OK, price, priceTime, v.marketValue(),
                    v.unrealizedGain(), v.unrealizedGainPercent(), null, null, null, null, List.of(),
                    "Dividend history temporarily unavailable.");
        }
        var total = DividendCalculator.withDividends(v, costBasis, received.total());
        return new HoldingValuationResponse(holdingId, currency, Status.OK, price, priceTime, v.marketValue(),
                v.unrealizedGain(), v.unrealizedGainPercent(), received.total(), total.valuePlusDividends(),
                total.totalReturn(), total.totalReturnPercent(), received.payments().reversed(), null);
    }

    static HoldingValuationResponse failed(long holdingId, String currency, Status status, String message) {
        return new HoldingValuationResponse(holdingId, currency, status, null, null, null, null, null,
                null, null, null, null, List.of(), message);
    }
}
