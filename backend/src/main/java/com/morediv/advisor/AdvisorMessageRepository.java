package com.morediv.advisor;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface AdvisorMessageRepository extends JpaRepository<AdvisorMessage, Long> {

    List<AdvisorMessage> findByPortfolioIdOrderByIdAsc(long portfolioId);

    /** Newest first; reverse for the conversation order. */
    List<AdvisorMessage> findTop20ByPortfolioIdOrderByIdDesc(long portfolioId);

    @Modifying
    @Query("delete from AdvisorMessage m where m.portfolioId = :portfolioId")
    int deleteByPortfolio(long portfolioId);

    // The overall chat (all portfolios): the user's messages without a portfolio.

    List<AdvisorMessage> findByUserIdAndPortfolioIdIsNullOrderByIdAsc(long userId);

    List<AdvisorMessage> findTop20ByUserIdAndPortfolioIdIsNullOrderByIdDesc(long userId);

    @Modifying
    @Query("delete from AdvisorMessage m where m.userId = :userId and m.portfolioId is null")
    int deleteOverall(long userId);
}
