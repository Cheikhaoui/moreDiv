package com.morediv.portfolio;

import java.math.BigDecimal;

/** A holding plus its position derived from the ledger. Money in the holding's currency. */
record HoldingResponse(
        long id,
        String symbol,
        String exchange,
        String isin,
        String name,
        String currency,
        AssetType assetType,
        BigDecimal quantity,
        BigDecimal costBasis,
        BigDecimal averageCost,
        BigDecimal realizedGain) {

    static HoldingResponse from(Holding h, LedgerCalculator.Position p) {
        return new HoldingResponse(h.getId(), h.getSymbol(), h.getExchange(), h.getIsin(), h.getName(),
                h.getCurrency(), h.getAssetType(), p.quantity(), p.costBasis(), p.averageCost(), p.realizedGain());
    }
}
