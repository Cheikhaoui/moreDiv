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
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** How the user invests, for all portfolios: one per user. Used by every chat. */
@Entity
@Table(name = "investor_profile")
class InvestorProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_tolerance", nullable = false, length = 10)
    private RiskTolerance riskTolerance;

    @Column(name = "max_loan_to_value", precision = 5, scale = 2)
    private BigDecimal maxLoanToValue;

    @Column(name = "monthly_contribution", precision = 19, scale = 4)
    private BigDecimal monthlyContribution;

    /** Currency of monthlyContribution. */
    @Column(nullable = false, length = 3)
    private String currency;

    @Column(length = 2000)
    private String preferences;

    // Limits, percent of all portfolios together (V7); null = no limit.
    @Column(name = "max_stock_weight", precision = 5, scale = 2)
    private BigDecimal maxStockWeight;

    @Column(name = "max_fund_weight", precision = 5, scale = 2)
    private BigDecimal maxFundWeight;

    @Column(name = "max_high_yield_stock_weight", precision = 5, scale = 2)
    private BigDecimal maxHighYieldStockWeight;

    @Column(name = "max_high_yield_weight", precision = 5, scale = 2)
    private BigDecimal maxHighYieldWeight;

    @Column(name = "max_stock_yield", precision = 5, scale = 2)
    private BigDecimal maxStockYield;

    @Column(name = "high_yield_from", precision = 5, scale = 2)
    private BigDecimal highYieldFrom;

    @Column(name = "max_currency_weight", precision = 5, scale = 2)
    private BigDecimal maxCurrencyWeight;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InvestorProfile() {
    }

    InvestorProfile(long userId) {
        this.userId = userId;
    }

    void update(RiskTolerance riskTolerance, BigDecimal maxLoanToValue, BigDecimal monthlyContribution, String currency,
                String preferences, PortfolioLimits limits) {
        var l = limits == null ? PortfolioLimits.NONE : limits;
        this.maxStockWeight = l.maxStockPercent();
        this.maxFundWeight = l.maxFundPercent();
        this.maxHighYieldStockWeight = l.maxHighYieldStockPercent();
        this.maxHighYieldWeight = l.maxHighYieldPercent();
        this.maxStockYield = l.maxStockYieldPercent();
        this.highYieldFrom = l.highYieldFromPercent();
        this.maxCurrencyWeight = l.maxCurrencyPercent();
        this.riskTolerance = riskTolerance;
        this.maxLoanToValue = maxLoanToValue;
        this.monthlyContribution = monthlyContribution;
        this.currency = currency;
        this.preferences = preferences;
    }

    RiskTolerance getRiskTolerance() { return riskTolerance; }
    BigDecimal getMaxLoanToValue() { return maxLoanToValue; }
    BigDecimal getMonthlyContribution() { return monthlyContribution; }
    String getCurrency() { return currency; }
    String getPreferences() { return preferences; }
    Instant getUpdatedAt() { return updatedAt; }

    PortfolioLimits getLimits() {
        return new PortfolioLimits(maxStockWeight, maxFundWeight, maxHighYieldStockWeight, maxHighYieldWeight,
                maxStockYield, highYieldFrom, maxCurrencyWeight);
    }
}
