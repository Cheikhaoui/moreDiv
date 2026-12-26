package com.morediv.advisor;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface AdvisorSessionRepository extends JpaRepository<AdvisorSession, Long> {

    /** The sessions of one portfolio, most recent first. */
    List<AdvisorSession> findByPortfolioIdOrderByUpdatedAtDesc(long portfolioId);

    /** The overall assistant's sessions (no portfolio), most recent first. */
    List<AdvisorSession> findByUserIdAndPortfolioIdIsNullOrderByUpdatedAtDesc(long userId);

    /** Only the user's own sessions: another user's id reads as not found. */
    Optional<AdvisorSession> findByIdAndUserId(long id, long userId);
}
