package com.morediv.statement;

/** An uploaded file. {@code contentType} is what the browser sent and may be null or generic. */
public record StatementDocument(String filename, String contentType, byte[] bytes) {
}
