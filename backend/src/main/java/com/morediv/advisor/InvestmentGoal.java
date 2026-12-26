package com.morediv.advisor;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** One of the things the user wants from a portfolio (a portfolio can have several). Amounts in the portfolio's base currency. */
@Entity
@Table(name = "investment_goal")
class InvestmentGoal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "portfolio_id", nullable = false, updatable = false)
    private long portfolioId;

    @Column(nullable = false, length = 1000)
    private String objective;

    @Column(name = "target_monthly_income", precision = 19, scale = 4)
    private BigDecimal targetMonthlyIncome;

    @Column(name = "target_date")
    private LocalDate targetDate;

    @Column(name = "monthly_contribution", precision = 19, scale = 4)
    private BigDecimal monthlyContribution;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_tolerance", nullable = false, length = 10)
    private RiskTolerance riskTolerance;

    @Column(name = "max_loan_to_value", precision = 5, scale = 2)
    private BigDecimal maxLoanToValue;

    @Column(length = 2000)
    private String preferences;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InvestmentGoal() {
    }

    InvestmentGoal(long portfolioId) {
        this.portfolioId = portfolioId;
    }

    void update(String objective, BigDecimal targetMonthlyIncome, LocalDate targetDate, BigDecimal monthlyContribution,
                RiskTolerance riskTolerance, BigDecimal maxLoanToValue, String preferences) {
        this.objective = objective;
        this.targetMonthlyIncome = targetMonthlyIncome;
        this.targetDate = targetDate;
        this.monthlyContribution = monthlyContribution;
        this.riskTolerance = riskTolerance;
        this.maxLoanToValue = maxLoanToValue;
        this.preferences = preferences;
    }

    Long getId() { return id; }
    long getPortfolioId() { return portfolioId; }
    String getObjective() { return objective; }
    BigDecimal getTargetMonthlyIncome() { return targetMonthlyIncome; }
    LocalDate getTargetDate() { return targetDate; }
    BigDecimal getMonthlyContribution() { return monthlyContribution; }
    RiskTolerance getRiskTolerance() { return riskTolerance; }
    BigDecimal getMaxLoanToValue() { return maxLoanToValue; }
    String getPreferences() { return preferences; }
    Instant getUpdatedAt() { return updatedAt; }
}
