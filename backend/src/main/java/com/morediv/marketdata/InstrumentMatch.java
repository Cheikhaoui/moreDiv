package com.morediv.marketdata;

/**
 * One search result.
 *
 * @param symbol       provider symbol, including any exchange suffix (e.g. "ASML.AS")
 * @param name         company or fund name
 * @param exchange     short exchange code (e.g. "AMS", "NYQ")
 * @param exchangeName readable exchange name (e.g. "Amsterdam", "NYSE")
 * @param type         EQUITY, ETF or MUTUALFUND
 */
public record InstrumentMatch(String symbol, String name, String exchange, String exchangeName, String type) {
}
