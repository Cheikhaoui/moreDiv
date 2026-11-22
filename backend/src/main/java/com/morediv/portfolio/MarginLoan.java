package com.morediv.portfolio;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/** The margin loan of a portfolio on one date, as entered by the user from the broker's statement. */
@Entity
@Table(name = "margin_loan")
class MarginLoan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "portfolio_id", nullable = false, updatable = false)
    private long portfolioId;

    @Column(name = "as_of", nullable = false, updatable = false)
    private LocalDate asOf;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "annual_rate", nullable = false, precision = 7, scale = 4)
    private BigDecimal annualRate;

    @Column(length = 500)
    private String note;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected MarginLoan() {
        // for JPA
    }

    MarginLoan(long portfolioId, LocalDate asOf) {
        this.portfolioId = portfolioId;
        this.asOf = asOf;
    }

    void update(BigDecimal amount, String currency, BigDecimal annualRate, String note) {
        this.amount = amount;
        this.currency = currency;
        this.annualRate = annualRate;
        this.note = note;
    }

    Long getId() { return id; }
    long getPortfolioId() { return portfolioId; }
    LocalDate getAsOf() { return asOf; }
    BigDecimal getAmount() { return amount; }
    String getCurrency() { return currency; }
    BigDecimal getAnnualRate() { return annualRate; }
    String getNote() { return note; }
}
