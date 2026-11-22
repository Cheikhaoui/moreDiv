package com.morediv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Verifies V1 applies on real PostgreSQL and that its key constraints hold. Each test rolls back. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class InitialSchemaMigrationTest {

    @Autowired
    JdbcTemplate jdbc;

    long portfolioId;
    long holdingId;

    @BeforeEach
    void seed() {
        long userId = insertId("INSERT INTO app_user (email, password_hash) VALUES ('me@example.com', 'x') RETURNING id");
        portfolioId = insertId("INSERT INTO portfolio (user_id, name, base_currency) VALUES (?, 'Main', 'EUR') RETURNING id", userId);
        holdingId = insertId("INSERT INTO holding (portfolio_id, symbol, currency) VALUES (?, 'KO', 'USD') RETURNING id", portfolioId);
    }

    @Test
    void acceptsValidBuyAndComputesDividendNetAmount() {
        jdbc.update("""
                INSERT INTO transaction (portfolio_id, holding_id, type, trade_date, quantity, price, amount, currency)
                VALUES (?, ?, 'BUY', DATE '2026-01-10', 10, 60, -600, 'USD')""", portfolioId, holdingId);

        jdbc.update("""
                INSERT INTO dividend_payment (holding_id, pay_date, quantity, amount_per_share, gross_amount, withholding_tax, currency)
                VALUES (?, DATE '2026-04-01', 10, 0.51, 5.10, 0.77, 'USD')""", holdingId);

        var net = jdbc.queryForObject("SELECT net_amount FROM dividend_payment WHERE holding_id = ?", BigDecimal.class, holdingId);
        assertThat(net).isEqualByComparingTo("4.33");
    }

    @Test
    void rejectsBuyWithoutQuantity() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO transaction (portfolio_id, holding_id, type, trade_date, price, amount, currency)
                VALUES (?, ?, 'BUY', DATE '2026-01-10', 60, -600, 'USD')""", portfolioId, holdingId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_transaction_trade_fields");
    }

    @Test
    void allowsCashOnlyDepositWithoutHolding() {
        jdbc.update("""
                INSERT INTO transaction (portfolio_id, type, trade_date, amount, currency)
                VALUES (?, 'DEPOSIT', DATE '2026-01-02', 5000, 'EUR')""", portfolioId);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM transaction", Long.class)).isEqualTo(1);
    }

    @Test
    void rejectsDuplicateEmailIgnoringCase() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO app_user (email, password_hash) VALUES ('ME@example.com', 'y')"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ux_app_user_email");
    }

    private long insertId(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }
}
