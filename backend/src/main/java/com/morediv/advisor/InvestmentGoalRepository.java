package com.morediv.advisor;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface InvestmentGoalRepository extends JpaRepository<InvestmentGoal, Long> {

    /** Oldest first: the order the user added them in. */
    List<InvestmentGoal> findByPortfolioIdOrderByIdAsc(long portfolioId);

    List<InvestmentGoal> findByPortfolioIdInOrderByIdAsc(Collection<Long> portfolioIds);

    Optional<InvestmentGoal> findByIdAndPortfolioId(long id, long portfolioId);
}
