package com.morediv.portfolio;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * One ledger row (table `transaction`; named PortfolioTransaction to avoid confusion with @Transactional).
 * Immutable: a wrong entry is deleted and re-entered, so the ledger is only ever appended to or trimmed.
 */
@Entity
@Table(name = "transaction")
class PortfolioTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "portfolio_id", nullable = false, updatable = false)
    private long portfolioId;

    /** Set for BUY/SELL, null for cash-only movements. */
    @Column(name = "holding_id", updatable = false)
    private Long holdingId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private TransactionType type;

    @Column(name = "trade_date", nullable = false, updatable = false)
    private LocalDate tradeDate;

    @Column(precision = 20, scale = 8, updatable = false)
    private BigDecimal quantity;

    @Column(precision = 20, scale = 8, updatable = false)
    private BigDecimal price;

    /** Signed cash impact in `currency`, fee included. Computed by {@link LedgerCalculator#cashImpact}. */
    @Column(nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal fee;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    /** Units of portfolio base currency per unit of `currency`. 1 when they're the same. */
    @Column(name = "fx_rate", nullable = false, precision = 20, scale = 10, updatable = false)
    private BigDecimal fxRate;

    @Column(length = 500, updatable = false)
    private String note;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PortfolioTransaction() {
        // for JPA
    }

    PortfolioTransaction(long portfolioId, Long holdingId, TransactionType type, LocalDate tradeDate,
                         BigDecimal quantity, BigDecimal price, BigDecimal amount, BigDecimal fee,
                         String currency, BigDecimal fxRate, String note) {
        this.portfolioId = portfolioId;
        this.holdingId = holdingId;
        this.type = type;
        this.tradeDate = tradeDate;
        this.quantity = quantity;
        this.price = price;
        this.amount = amount;
        this.fee = fee;
        this.currency = currency;
        this.fxRate = fxRate;
        this.note = note;
    }

    Long getId() { return id; }
    long getPortfolioId() { return portfolioId; }
    Long getHoldingId() { return holdingId; }
    TransactionType getType() { return type; }
    LocalDate getTradeDate() { return tradeDate; }
    BigDecimal getQuantity() { return quantity; }
    BigDecimal getPrice() { return price; }
    BigDecimal getAmount() { return amount; }
    BigDecimal getFee() { return fee; }
    String getCurrency() { return currency; }
    BigDecimal getFxRate() { return fxRate; }
    String getNote() { return note; }
    Instant getCreatedAt() { return createdAt; }

    LedgerCalculator.Trade toTrade() {
        return new LedgerCalculator.Trade(id, tradeDate, type, quantity, price, fee);
    }
}
