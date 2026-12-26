package com.morediv.advisor;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface InvestmentGoalRepository extends JpaRepository<InvestmentGoal, Long> {

    /** All of the user's goals, oldest first (the order they were added in). */
    List<InvestmentGoal> findByUserIdOrderByIdAsc(long userId);

    /** The goals that apply to one portfolio: those for all portfolios and its own. */
    @Query("""
            select g from InvestmentGoal g
            where g.userId = :userId and (g.portfolioId is null or g.portfolioId = :portfolioId)
            order by g.id""")
    List<InvestmentGoal> findApplyingTo(long userId, long portfolioId);

    Optional<InvestmentGoal> findByIdAndUserId(long id, long userId);
}
