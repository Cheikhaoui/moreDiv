package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;

import com.morediv.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Runs against real PostgreSQL, so Hibernate's schema validation checks the entity matches V1. */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class PortfolioRepositoryTest {

    @Autowired
    PortfolioRepository repository;

    @Autowired
    JdbcClient jdbc;

    long alice;
    long bob;

    @BeforeEach
    void users() {
        alice = insertUser("alice@example.com");
        bob = insertUser("bob@example.com");
    }

    @Test
    void savesAndScopesPortfoliosByUser() {
        var saved = repository.saveAndFlush(new Portfolio(alice, "Main", "IBKR", "EUR", true));
        repository.saveAndFlush(new Portfolio(bob, "Bob's", null, "USD", false));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(repository.findByUserIdOrderByNameAsc(alice)).extracting(Portfolio::getName).containsExactly("Main");
        assertThat(repository.findByIdAndUserId(saved.getId(), bob)).isEmpty();
        assertThat(repository.findByIdAndUserId(saved.getId(), alice)).get()
                .satisfies(p -> {
                    assertThat(p.getBaseCurrency()).isEqualTo("EUR");
                    assertThat(p.isMarginEnabled()).isTrue();
                });
    }

    @Test
    void detectsDuplicateNamesPerUser() {
        var main = repository.saveAndFlush(new Portfolio(alice, "Main", null, "EUR", false));

        assertThat(repository.existsByUserIdAndName(alice, "Main")).isTrue();
        assertThat(repository.existsByUserIdAndName(bob, "Main")).isFalse();
        assertThat(repository.existsByUserIdAndNameAndIdNot(alice, "Main", main.getId())).isFalse();
    }

    private long insertUser(String email) {
        return jdbc.sql("INSERT INTO app_user (email, password_hash) VALUES (:e, 'x') RETURNING id")
                .param("e", email).query(Long.class).single();
    }
}
