package com.morediv.statement;

/** Turns a document into trades. The only type other features use, so the AI provider can be replaced. */
public interface StatementReader {

    /**
     * @throws UnsupportedDocumentException if the file type can't be read or the file is empty/corrupt
     * @throws StatementReaderUnavailableException if the AI service isn't configured or doesn't answer
     */
    StatementExtraction read(StatementDocument document);
}
