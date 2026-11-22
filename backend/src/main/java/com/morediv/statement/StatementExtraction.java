package com.morediv.statement;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/** What Claude returns for one document (also the structured-output schema). */
public record StatementExtraction(
        @JsonPropertyDescription("Every buy and sell of stocks, ETFs or funds in the document, in document order")
        List<ExtractedTrade> trades,
        @JsonPropertyDescription("Short remarks for the user, e.g. dividends or deposits that were skipped, or pages that could not be read")
        List<String> notes) {

    public StatementExtraction {
        trades = trades == null ? List.of() : List.copyOf(trades);
        notes = notes == null ? List.of() : List.copyOf(notes);
    }
}
