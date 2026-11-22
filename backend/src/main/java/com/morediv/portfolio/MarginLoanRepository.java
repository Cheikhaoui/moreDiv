package com.morediv.portfolio;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface MarginLoanRepository extends JpaRepository<MarginLoan, Long> {

    /** Newest first: the first element is the current loan. */
    List<MarginLoan> findByPortfolioIdOrderByAsOfDesc(long portfolioId);

    Optional<MarginLoan> findByPortfolioIdAndAsOf(long portfolioId, LocalDate asOf);

    Optional<MarginLoan> findByIdAndPortfolioId(long id, long portfolioId);
}
