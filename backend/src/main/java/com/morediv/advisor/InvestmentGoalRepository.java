package com.morediv.advisor;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface InvestmentGoalRepository extends JpaRepository<InvestmentGoal, Long> {

    Optional<InvestmentGoal> findByPortfolioId(long portfolioId);

    List<InvestmentGoal> findByPortfolioIdIn(Collection<Long> portfolioIds);
}
