package com.morediv.portfolio;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Prices quoted in a currency's minor unit. London Stock Exchange prices are in pence (GBX, Yahoo writes
 * "GBp"), while holdings are kept in pounds (GBP). Brokers usually show pence, so users enter pence.
 */
final class PriceUnits {

    /** Scale of the price column (numeric(20,8)). */
    private static final int PRICE_SCALE = 8;

    private PriceUnits() {
    }

    /** "GBX" (ISO-style) or "GBp" (Yahoo). Case matters: "GBP" is pounds, "GBp" is pence. */
    static boolean isPence(String currency) {
        return "GBX".equalsIgnoreCase(currency) || "GBp".equals(currency);
    }

    /**
     * @param priceCurrency the unit the user entered the price in; null means the holding's currency
     * @throws IllegalArgumentException if the unit can't be converted to the holding's currency
     */
    static BigDecimal toHoldingCurrency(BigDecimal price, String priceCurrency, String holdingCurrency) {
        if (priceCurrency == null) {
            return price;
        }
        // Check pence first: a case-insensitive comparison would wrongly treat "GBp" as "GBP".
        if (isPence(priceCurrency)) {
            if (!"GBP".equals(holdingCurrency)) {
                throw new IllegalArgumentException("must be " + holdingCurrency);
            }
            return price.movePointLeft(2).setScale(Math.min(PRICE_SCALE, price.scale() + 2), RoundingMode.HALF_EVEN);
        }
        if (priceCurrency.equalsIgnoreCase(holdingCurrency)) {
            return price;
        }
        throw new IllegalArgumentException(
                "must be " + holdingCurrency + ("GBP".equals(holdingCurrency) ? " or GBX (pence)" : ""));
    }
}
