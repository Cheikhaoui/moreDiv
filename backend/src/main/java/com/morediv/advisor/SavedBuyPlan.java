package com.morediv.advisor;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/** The buy plan a user kept for one month: a JSON snapshot, never recomputed. */
@Entity
@Table(name = "saved_buy_plan")
class SavedBuyPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private long userId;

    /** The first day of the month. */
    @Column(nullable = false, updatable = false)
    private LocalDate month;

    @Column(name = "portfolio_id")
    private Long portfolioId;

    /** A {@link BuyPlanResponse} as JSON. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String plan;

    /** A list of {@link SaveBuyPlanRequest.Entry} as JSON. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String discussion;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SavedBuyPlan() {
    }

    SavedBuyPlan(long userId, LocalDate month) {
        this.userId = userId;
        this.month = month.withDayOfMonth(1);
    }

    /** Replaces the month's plan (saving again in the same month). */
    void replace(long portfolioId, String plan, String discussion) {
        this.portfolioId = portfolioId;
        this.plan = plan;
        this.discussion = discussion;
    }

    Long getId() { return id; }
    Long getPortfolioId() { return portfolioId; }
    LocalDate getMonth() { return month; }
    String getPlan() { return plan; }
    String getDiscussion() { return discussion; }
    Instant getUpdatedAt() { return updatedAt; }
}
