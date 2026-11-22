package com.morediv.marketdata;

public class UnknownSymbolException extends RuntimeException {

    public UnknownSymbolException(String symbol) {
        super("No market data found for symbol " + symbol);
    }
}
