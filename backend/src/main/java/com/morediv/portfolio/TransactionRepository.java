package com.morediv.portfolio;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface TransactionRepository extends JpaRepository<PortfolioTransaction, Long> {

    /** Newest first, for display. */
    List<PortfolioTransaction> findByPortfolioIdOrderByTradeDateDescIdDesc(long portfolioId);

    List<PortfolioTransaction> findByHoldingId(long holdingId);

    Optional<PortfolioTransaction> findByIdAndPortfolioId(long id, long portfolioId);

    /**
     * Ledger rows are otherwise never changed (their columns are not updatable). The one exception:
     * when the user corrects a holding's currency, its trades are relabelled with it.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update PortfolioTransaction t set t.currency = :currency where t.holdingId = :holdingId")
    int relabelCurrency(long holdingId, String currency);
}
