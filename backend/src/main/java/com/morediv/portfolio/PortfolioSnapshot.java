package com.morediv.portfolio;

import java.math.BigDecimal;
import java.util.List;

/**
 * Read-only picture of a portfolio at live prices, for other features (the investment assistant).
 * Every number is computed in this feature's unit-tested Java; totals are in the base currency.
 *
 * @param holdingsValue      market value of the holdings that could be valued
 * @param loan               current margin loan; null if it could not be converted to the base currency
 * @param netValue           holdingsValue - loan
 * @param holdingsNotValued  open holdings left out of the totals (no price or no exchange rate)
 */
public record PortfolioSnapshot(
        long portfolioId,
        String name,
        String baseCurrency,
        boolean marginEnabled,
        BigDecimal holdingsValue,
        BigDecimal loan,
        BigDecimal netValue,
        BigDecimal loanToValuePercent,
        BigDecimal loanAnnualRatePercent,
        BigDecimal loanAnnualInterest,
        List<Cushion> cushions,
        List<Position> positions,
        int holdingsNotValued) {

    /**
     * An open holding. Money in the holding's currency unless the name says "InBase".
     *
     * @param rateToBase        1 unit of {@code currency} in the base currency; null if unknown
     * @param weightPercent     share of holdingsValue; null if the holding could not be valued
     * @param dividendsReceived gross dividends since the first buy; null if the history could not be loaded
     * @param priceStatus       OK, or why there is no price (UNAVAILABLE, UNKNOWN_SYMBOL, CURRENCY_MISMATCH)
     */
    public record Position(
            String symbol,
            String name,
            String assetType,
            String currency,
            BigDecimal shares,
            BigDecimal costBasis,
            BigDecimal averageCost,
            BigDecimal price,
            BigDecimal marketValue,
            BigDecimal rateToBase,
            BigDecimal marketValueInBase,
            BigDecimal weightPercent,
            BigDecimal unrealizedGain,
            BigDecimal unrealizedGainPercent,
            BigDecimal dividendsReceived,
            String priceStatus) {
    }

    /** Prices can fall {@code maxPriceDropPercent} before the loan reaches {@code loanToValuePercent} of the value. */
    public record Cushion(BigDecimal loanToValuePercent, BigDecimal maxPriceDropPercent) {
    }
}
