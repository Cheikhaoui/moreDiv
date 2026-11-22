package com.morediv.marketdata;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Source of instrument search results and prices. The only type other features should use,
 * so the provider (today Yahoo Finance) can be replaced without touching them.
 */
public interface MarketDataProvider {

    /**
     * Stocks, ETFs and funds matching a name, ticker or ISIN fragment, best match first.
     *
     * @throws MarketDataUnavailableException if the provider can't be reached or refuses the request
     */
    List<InstrumentMatch> search(String query);

    /**
     * Latest price for a provider symbol (e.g. "KO", "ASML.AS").
     *
     * @throws UnknownSymbolException          if the provider doesn't know the symbol
     * @throws MarketDataUnavailableException if the provider can't be reached or refuses the request
     */
    Quote quote(String symbol);

    /**
     * How much one unit of {@code from} is worth in {@code to}, e.g. exchangeRate("USD", "EUR") = 0.9112
     * means 1 USD = 0.9112 EUR. Returns exactly 1 for the same currency. ISO codes (use GBP, not GBp).
     *
     * @throws UnknownSymbolException          if the provider has no rate for this pair
     * @throws MarketDataUnavailableException if the provider can't be reached or refuses the request
     */
    BigDecimal exchangeRate(String from, String to);

    /**
     * Cash dividends with an ex-date from {@code from} until today, oldest first.
     *
     * @throws UnknownSymbolException          if the provider doesn't know the symbol
     * @throws MarketDataUnavailableException if the provider can't be reached or refuses the request
     */
    List<DividendEvent> dividends(String symbol, LocalDate from);
}
