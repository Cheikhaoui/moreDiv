package com.morediv.portfolio;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface TransactionRepository extends JpaRepository<PortfolioTransaction, Long> {

    /** Newest first, for display. */
    List<PortfolioTransaction> findByPortfolioIdOrderByTradeDateDescIdDesc(long portfolioId);

    List<PortfolioTransaction> findByHoldingId(long holdingId);

    Optional<PortfolioTransaction> findByIdAndPortfolioId(long id, long portfolioId);
}
