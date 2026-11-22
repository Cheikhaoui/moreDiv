package com.morediv.portfolio;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface HoldingRepository extends JpaRepository<Holding, Long> {

    List<Holding> findByPortfolioIdOrderBySymbolAsc(long portfolioId);

    Optional<Holding> findByIdAndPortfolioId(long id, long portfolioId);

    /** Mirrors uq_holding_symbol (NULLS NOT DISTINCT): a null exchange matches another null exchange. */
    @Query("""
            select count(h) > 0 from Holding h
            where h.portfolioId = :portfolioId and h.symbol = :symbol
              and (h.exchange = :exchange or (h.exchange is null and :exchange is null))""")
    boolean existsSymbol(long portfolioId, String symbol, String exchange);
}
