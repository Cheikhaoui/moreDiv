package com.morediv.marketdata;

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
}
