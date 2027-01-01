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
import java.time.LocalDate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One stock of a saved plan that the user bought or skipped (table saved_buy_plan_step). Never changed: undo deletes it. */
@Entity
@Table(name = "saved_buy_plan_step")
class PlanStep {

    enum Status { BOUGHT, SKIPPED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "saved_buy_plan_id", nullable = false, updatable = false)
    private long planId;

    @Column(nullable = false, length = 20, updatable = false)
    private String symbol;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private Status status;

    @Column(name = "trade_date", updatable = false)
    private LocalDate tradeDate;

    @Column(precision = 20, scale = 8, updatable = false)
    private BigDecimal shares;

    @Column(precision = 20, scale = 8, updatable = false)
    private BigDecimal price;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3, updatable = false)
    private String currency;

    @Column(name = "transaction_id", updatable = false)
    private Long transactionId;

    @Column(name = "holding_created", nullable = false, updatable = false)
    private boolean holdingCreated;

    protected PlanStep() {
    }

    private PlanStep(long planId, String symbol, Status status) {
        this.planId = planId;
        this.symbol = symbol;
        this.status = status;
    }

    static PlanStep skipped(long planId, String symbol) {
        return new PlanStep(planId, symbol, Status.SKIPPED);
    }

    static PlanStep bought(long planId, String symbol, LocalDate tradeDate, BigDecimal shares, BigDecimal price,
                           String currency, long transactionId, boolean holdingCreated) {
        var s = new PlanStep(planId, symbol, Status.BOUGHT);
        s.tradeDate = tradeDate;
        s.shares = shares;
        s.price = price;
        s.currency = currency;
        s.transactionId = transactionId;
        s.holdingCreated = holdingCreated;
        return s;
    }

    String getSymbol() { return symbol; }
    Status getStatus() { return status; }
    LocalDate getTradeDate() { return tradeDate; }
    BigDecimal getShares() { return shares; }
    BigDecimal getPrice() { return price; }
    String getCurrency() { return currency; }
    Long getTransactionId() { return transactionId; }
    boolean isHoldingCreated() { return holdingCreated; }
}
