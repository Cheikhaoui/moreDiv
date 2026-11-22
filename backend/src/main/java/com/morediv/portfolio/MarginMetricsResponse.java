package com.morediv.portfolio;

import java.math.BigDecimal;
import java.util.List;

/**
 * Margin risk of a portfolio, every amount in the portfolio's base currency.
 *
 * @param portfolioValue      market value of the holdings that could be valued
 * @param loan                current loan converted to base currency; null if it could not be converted
 * @param equity              portfolioValue - loan: what is really yours
 * @param loanToValuePercent  loan / portfolioValue in percent
 * @param annualInterest      loan x rate for one year
 * @param cushions            how far prices can fall before the loan-to-value reaches each limit
 * @param exchangeRates       rates used, so the numbers can be checked
 * @param holdingsNotValued   open holdings left out (no price or no rate); when > 0 the value is too low
 */
record MarginMetricsResponse(
        String baseCurrency,
        BigDecimal portfolioValue,
        BigDecimal loan,
        BigDecimal equity,
        BigDecimal loanToValuePercent,
        BigDecimal annualRate,
        BigDecimal annualInterest,
        List<Cushion> cushions,
        List<ExchangeRate> exchangeRates,
        int holdingsValued,
        int holdingsNotValued) {

    /** Prices can fall {@code maxDropPercent} before the loan reaches {@code loanToValuePercent} of the value. */
    record Cushion(BigDecimal loanToValuePercent, BigDecimal maxDropPercent) {
    }

    /** 1 {@code from} = {@code rate} {@code to}. */
    record ExchangeRate(String from, String to, BigDecimal rate) {
    }
}
