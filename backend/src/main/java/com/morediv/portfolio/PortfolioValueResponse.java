package com.morediv.portfolio;

import java.math.BigDecimal;

/**
 * What a portfolio is worth, in its base currency.
 *
 * @param holdingsValue     market value of the holdings that could be valued
 * @param loan              current margin loan; null if it could not be converted (then netValue is null too)
 * @param netValue          holdingsValue - loan
 * @param holdingsNotValued open holdings left out (no price or no rate); when > 0 the value is too low
 */
record PortfolioValueResponse(
        String baseCurrency,
        BigDecimal holdingsValue,
        BigDecimal loan,
        BigDecimal netValue,
        int holdingsNotValued) {

    static PortfolioValueResponse from(MarginMetricsResponse m) {
        return new PortfolioValueResponse(m.baseCurrency(), m.portfolioValue(), m.loan(), m.equity(),
                m.holdingsNotValued());
    }
}
