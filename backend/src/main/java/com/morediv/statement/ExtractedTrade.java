package com.morediv.statement;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * One buy or sell exactly as written in the document. Numbers stay strings ("1302.50") so nothing is
 * rounded before Java parses and checks them; anything missing is null.
 *
 * <p>Uses Jackson 2 annotations ({@code com.fasterxml}) on purpose: the Anthropic SDK builds the JSON
 * schema it sends to Claude from them.
 */
public record ExtractedTrade(
        @JsonPropertyDescription("Trade date as YYYY-MM-DD (convert from the document's date format)")
        String tradeDate,
        @JsonPropertyDescription("BUY or SELL")
        String type,
        @JsonPropertyDescription("Ticker symbol exactly as written in the document, or null")
        String symbol,
        @JsonPropertyDescription("12-character ISIN if written in the document, or null")
        String isin,
        @JsonPropertyDescription("Security name as written, or null")
        String name,
        @JsonPropertyDescription("Exchange or market as written (e.g. NYSE, LSE, AEB), or null")
        String exchange,
        @JsonPropertyDescription("Number of shares as a plain positive decimal, e.g. 160 or 2.5. No thousands separators")
        String quantity,
        @JsonPropertyDescription("Price per share as a plain decimal exactly as written, e.g. 1302.5. Null if not written. Never compute it")
        String price,
        @JsonPropertyDescription("Currency or unit of the price as written: ISO code such as USD, EUR, GBP, or GBX for pence")
        String priceCurrency,
        @JsonPropertyDescription("Commission/fees as a plain positive decimal, or null if not written. Never add up several fees yourself; put the parts in note instead")
        String fee,
        @JsonPropertyDescription("Currency of the fee, or null")
        String feeCurrency,
        @JsonPropertyDescription("The original line or row this trade comes from, copied verbatim")
        String sourceText,
        @JsonPropertyDescription("Anything unclear about this trade, or null")
        String note) {
}
