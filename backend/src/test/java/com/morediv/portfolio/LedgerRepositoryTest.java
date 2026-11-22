package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;

import com.morediv.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Holding + PortfolioTransaction against real PostgreSQL; schema validation checks both entities match V1. */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class LedgerRepositoryTest {

    @Autowired
    HoldingRepository holdings;

    @Autowired
    TransactionRepository transactions;

    @Autowired
    JdbcClient jdbc;

    long portfolioId;

    @BeforeEach
    void portfolio() {
        long userId = jdbc.sql("INSERT INTO app_user (email, password_hash) VALUES ('l@example.com', 'x') RETURNING id")
                .query(Long.class).single();
        portfolioId = jdbc.sql("INSERT INTO portfolio (user_id, name, base_currency) VALUES (:u, 'Main', 'EUR') RETURNING id")
                .param("u", userId).query(Long.class).single();
    }

    @Test
    void existsSymbolTreatsNullExchangesAsEqual() {
        holdings.saveAndFlush(new Holding(portfolioId, "KO", null, null, "Coca-Cola", "USD", AssetType.STOCK));
        holdings.saveAndFlush(new Holding(portfolioId, "ASML", "AEX", "NL0010273215", "ASML", "EUR", AssetType.STOCK));

        assertThat(holdings.existsSymbol(portfolioId, "KO", null)).isTrue();
        assertThat(holdings.existsSymbol(portfolioId, "KO", "NYSE")).isFalse();
        assertThat(holdings.existsSymbol(portfolioId, "ASML", "AEX")).isTrue();
        assertThat(holdings.existsSymbol(portfolioId, "ASML", null)).isFalse();
    }

    @Test
    void storesTradesAndCashMovementsNewestFirst() {
        var ko = holdings.saveAndFlush(new Holding(portfolioId, "KO", null, null, null, "USD", AssetType.STOCK));
        transactions.saveAndFlush(new PortfolioTransaction(portfolioId, null, TransactionType.DEPOSIT, LocalDate.parse("2026-01-02"),
                null, null, new BigDecimal("1000.0000"), BigDecimal.ZERO, "USD", BigDecimal.ONE, "first deposit"));
        var buy = transactions.saveAndFlush(new PortfolioTransaction(portfolioId, ko.getId(), TransactionType.BUY, LocalDate.parse("2026-01-10"),
                new BigDecimal("10"), new BigDecimal("60"), new BigDecimal("-601.0000"), BigDecimal.ONE, "USD", BigDecimal.ONE, null));

        assertThat(transactions.findByPortfolioIdOrderByTradeDateDescIdDesc(portfolioId))
                .extracting(PortfolioTransaction::getType)
                .containsExactly(TransactionType.BUY, TransactionType.DEPOSIT);
        assertThat(transactions.findByHoldingId(ko.getId())).singleElement()
                .satisfies(t -> assertThat(t.getAmount()).isEqualByComparingTo("-601"));
        assertThat(transactions.findByIdAndPortfolioId(buy.getId(), portfolioId + 1)).isEmpty();
    }
}
