package com.morediv.portfolio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Trades read from a document, ready for review. Nothing is saved yet. Fields that could not be read
 * are null and explained in {@code warnings}.
 */
record ImportPreviewResponse(String filename, List<Row> rows, List<String> notes) {

    /**
     * @param holdingId     existing holding this trade belongs to; null = a new holding will be created
     * @param priceCurrency "GBX" when the price is in pence, otherwise null (= {@code currency})
     * @param duplicate     the same trade is already in the portfolio (probably imported before)
     * @param sourceText    the document line it was read from, so the user can compare
     */
    record Row(
            int index,
            LocalDate tradeDate,
            TransactionType type,
            Long holdingId,
            String symbol,
            String name,
            String isin,
            String currency,
            BigDecimal quantity,
            BigDecimal price,
            String priceCurrency,
            BigDecimal fee,
            boolean duplicate,
            List<String> warnings,
            String sourceText) {
    }
}
