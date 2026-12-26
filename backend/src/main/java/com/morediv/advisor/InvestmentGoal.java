package com.morediv.advisor;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * Something the user wants to reach: with all portfolios together (no portfolio) or with one portfolio.
 * How the user invests (risk, loan limit, preferences) is in {@link InvestorProfile}, not here.
 */
@Entity
@Table(name = "investment_goal")
class InvestmentGoal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private long userId;

    /** null: the goal is for all of the user's portfolios together. */
    @Column(name = "portfolio_id")
    private Long portfolioId;

    @Column(nullable = false, length = 1000)
    private String objective;

    @Column(name = "target_monthly_income", precision = 19, scale = 4)
    private BigDecimal targetMonthlyIncome;

    /** Currency of targetMonthlyIncome. */
    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "target_date")
    private LocalDate targetDate;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InvestmentGoal() {
    }

    InvestmentGoal(long userId) {
        this.userId = userId;
    }

    void update(Long portfolioId, String objective, BigDecimal targetMonthlyIncome, String currency, LocalDate targetDate) {
        this.portfolioId = portfolioId;
        this.objective = objective;
        this.targetMonthlyIncome = targetMonthlyIncome;
        this.currency = currency;
        this.targetDate = targetDate;
    }

    Long getId() { return id; }
    Long getPortfolioId() { return portfolioId; }
    String getObjective() { return objective; }
    BigDecimal getTargetMonthlyIncome() { return targetMonthlyIncome; }
    String getCurrency() { return currency; }
    LocalDate getTargetDate() { return targetDate; }
    Instant getUpdatedAt() { return updatedAt; }
}
