package com.morediv.portfolio;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/** One instrument within one portfolio. Its quantity and cost are derived from transactions. */
@Entity
@Table(name = "holding")
class Holding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "portfolio_id", nullable = false, updatable = false)
    private long portfolioId;

    @Column(nullable = false, length = 20)
    private String symbol;

    @Column(length = 20)
    private String exchange;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 12)
    private String isin;

    @Column(length = 200)
    private String name;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "asset_type", nullable = false, length = 20)
    private AssetType assetType;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Holding() {
        // for JPA
    }

    Holding(long portfolioId, String symbol, String exchange, String isin, String name, String currency, AssetType assetType) {
        this.portfolioId = portfolioId;
        this.symbol = symbol;
        this.exchange = exchange;
        this.isin = isin;
        this.name = name;
        this.currency = currency;
        this.assetType = assetType;
    }

    void update(String symbol, String exchange, String isin, String name, String currency, AssetType assetType) {
        this.symbol = symbol;
        this.exchange = exchange;
        this.isin = isin;
        this.name = name;
        this.currency = currency;
        this.assetType = assetType;
    }

    Long getId() { return id; }
    long getPortfolioId() { return portfolioId; }
    String getSymbol() { return symbol; }
    String getExchange() { return exchange; }
    String getIsin() { return isin; }
    String getName() { return name; }
    String getCurrency() { return currency; }
    AssetType getAssetType() { return assetType; }
}
