package com.morediv.marketdata;

public class UnknownSymbolException extends RuntimeException {

    UnknownSymbolException(String symbol) {
        super("No market data found for symbol " + symbol);
    }
}
