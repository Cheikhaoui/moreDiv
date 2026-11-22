package com.morediv.portfolio;

import java.math.BigDecimal;
import java.time.LocalDate;

record TransactionResponse(
        long id,
        TransactionType type,
        LocalDate tradeDate,
        Long holdingId,
        String symbol,
        BigDecimal quantity,
        BigDecimal price,
        BigDecimal fee,
        BigDecimal amount,
        String currency,
        BigDecimal fxRate,
        String note) {

    static TransactionResponse from(PortfolioTransaction t, String symbol) {
        return new TransactionResponse(t.getId(), t.getType(), t.getTradeDate(), t.getHoldingId(), symbol,
                t.getQuantity(), t.getPrice(), t.getFee(), t.getAmount(), t.getCurrency(), t.getFxRate(), t.getNote());
    }
}
