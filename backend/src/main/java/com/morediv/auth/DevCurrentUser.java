package com.morediv.auth;

import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Temporary stand-in until Spring Security + JWT: every request acts as one dev user,
 * created on first use. Replaced (not extended) when real auth arrives.
 *
 * <p>The default email keeps the project's original name (Rijk) on purpose: changing it would create a
 * new dev user, and existing local portfolios would no longer belong to the current user.
 *
 * <p>{@link #id()} is often first called from inside a read-only transaction (e.g. listing portfolios),
 * where Postgres rejects any INSERT. So it only reads there, and creates a missing user in its own
 * new read-write transaction.
 */
@Component
class DevCurrentUser implements CurrentUser {

    private final JdbcClient jdbc;
    private final TransactionTemplate newWriteTransaction;
    private final String email;
    private volatile Long cachedId;

    DevCurrentUser(JdbcClient jdbc, PlatformTransactionManager transactionManager,
                   @Value("${morediv.dev-user.email:dev@rijk.local}") String email) {
        this.jdbc = jdbc;
        this.newWriteTransaction = new TransactionTemplate(transactionManager);
        // REQUIRES_NEW suspends the caller's (possibly read-only) transaction and starts a separate one.
        this.newWriteTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.email = email;
    }

    @Override
    public long id() {
        Long id = cachedId;
        if (id == null) {
            id = find().orElseGet(this::create);
            cachedId = id;
        }
        return id;
    }

    private Optional<Long> find() {
        return jdbc.sql("SELECT id FROM app_user WHERE lower(email) = lower(:email)")
                .param("email", email)
                .query(Long.class)
                .optional();
    }

    private long create() {
        Long id = newWriteTransaction.execute(status -> {
            // ON CONFLICT targets the unique index on lower(email), so concurrent first calls are safe.
            jdbc.sql("""
                    INSERT INTO app_user (email, password_hash, display_name)
                    VALUES (:email, '!dev-no-login', 'Dev user')
                    ON CONFLICT ((lower(email))) DO NOTHING""")
                    .param("email", email)
                    .update();
            return find().orElseThrow();
        });
        return id;
    }
}
