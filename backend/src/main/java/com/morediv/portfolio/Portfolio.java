package com.morediv.portfolio;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/** A named account at a broker. Positions and cash are derived from its transactions, not stored here. */
@Entity
@Table(name = "portfolio")
class Portfolio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Plain id, not a JPA relation: app_user belongs to the auth feature. */
    @Column(name = "user_id", nullable = false, updatable = false)
    private long userId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 50)
    private String broker;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "base_currency", nullable = false, length = 3)
    private String baseCurrency;

    @Column(name = "margin_enabled", nullable = false)
    private boolean marginEnabled;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Portfolio() {
        // for JPA
    }

    Portfolio(long userId, String name, String broker, String baseCurrency, boolean marginEnabled) {
        this.userId = userId;
        update(name, broker, baseCurrency, marginEnabled);
    }

    void update(String name, String broker, String baseCurrency, boolean marginEnabled) {
        this.name = name;
        this.broker = broker;
        this.baseCurrency = baseCurrency;
        this.marginEnabled = marginEnabled;
    }

    Long getId() { return id; }
    long getUserId() { return userId; }
    String getName() { return name; }
    String getBroker() { return broker; }
    String getBaseCurrency() { return baseCurrency; }
    boolean isMarginEnabled() { return marginEnabled; }
    Instant getCreatedAt() { return createdAt; }
    Instant getUpdatedAt() { return updatedAt; }
}
