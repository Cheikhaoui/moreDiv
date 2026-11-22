package com.morediv.marketdata;

/** The provider is down, slow, rate-limiting us, or answered with something we can't read. */
public class MarketDataUnavailableException extends RuntimeException {

    public MarketDataUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
