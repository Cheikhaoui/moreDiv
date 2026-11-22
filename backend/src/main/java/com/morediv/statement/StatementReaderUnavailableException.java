package com.morediv.statement;

/** The AI service is not configured (no API key) or failed; trying again later may work. */
public class StatementReaderUnavailableException extends RuntimeException {

    public StatementReaderUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
