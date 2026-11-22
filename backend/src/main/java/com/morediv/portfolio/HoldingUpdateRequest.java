package com.morediv.portfolio;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Corrects a holding's details (e.g. "ASML" -> "ASML.AS", or a wrong currency). Its trades are kept.
 * Changing the currency only relabels them: prices and fees stay the numbers that were entered.
 */
record HoldingUpdateRequest(
        @NotBlank @Size(max = 20) String symbol,
        @Size(max = 20) String exchange,
        @Pattern(regexp = "|[A-Za-z]{2}[A-Za-z0-9]{9}[0-9]", message = "must be a 12-character ISIN, e.g. US1912161007") String isin,
        @Size(max = 200) String name,
        @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter ISO currency code, e.g. USD") String currency,
        AssetType assetType) {
}
