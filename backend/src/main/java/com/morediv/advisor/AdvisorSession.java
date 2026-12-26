package com.morediv.advisor;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** One chat with the assistant: about one portfolio, or about all of them (no portfolio). */
@Entity
@Table(name = "advisor_session")
class AdvisorSession {

    static final int TITLE_LENGTH = 80;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private long userId;

    /** null for the overall assistant (all portfolios). */
    @Column(name = "portfolio_id", updatable = false)
    private Long portfolioId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AdvisorSession() {
    }

    /** A new session, titled after its first question. */
    AdvisorSession(long userId, Long portfolioId, String firstQuestion) {
        this.userId = userId;
        this.portfolioId = portfolioId;
        this.title = title(firstQuestion);
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    /** A question was answered: the session moves to the top of the list. */
    void touch() {
        updatedAt = Instant.now();
    }

    static String title(String question) {
        String oneLine = question.strip().replaceAll("\\s+", " ");
        return oneLine.length() <= TITLE_LENGTH ? oneLine : oneLine.substring(0, TITLE_LENGTH - 1).strip() + "…";
    }

    Long getId() { return id; }
    long getUserId() { return userId; }
    Long getPortfolioId() { return portfolioId; }
    String getTitle() { return title; }
    Instant getUpdatedAt() { return updatedAt; }
}
