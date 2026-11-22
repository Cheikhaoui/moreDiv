package com.morediv.statement;

/** The file can't be read: unknown type, empty, corrupt, too long, or the model declined it. */
public class UnsupportedDocumentException extends RuntimeException {

    public UnsupportedDocumentException(String message) {
        super(message);
    }

    public UnsupportedDocumentException(String message, Throwable cause) {
        super(message, cause);
    }
}
