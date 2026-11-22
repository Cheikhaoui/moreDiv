package com.morediv.portfolio;

import java.time.Instant;

record PortfolioResponse(
        long id,
        String name,
        String broker,
        String baseCurrency,
        boolean marginEnabled,
        Instant createdAt,
        Instant updatedAt) {

    static PortfolioResponse from(Portfolio p) {
        return new PortfolioResponse(p.getId(), p.getName(), p.getBroker(), p.getBaseCurrency(),
                p.isMarginEnabled(), p.getCreatedAt(), p.getUpdatedAt());
    }
}
