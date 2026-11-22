package com.morediv.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Temporary stand-in until Spring Security + JWT: every request acts as one dev user,
 * created on first use. Replaced (not extended) when real auth arrives.
 *
 * <p>The default email keeps the project's original name (Rijk) on purpose: changing it would create a
 * new dev user, and existing local portfolios would no longer belong to the current user.
 */
@Component
class DevCurrentUser implements CurrentUser {

    private final JdbcClient jdbc;
    private final String email;
    private volatile Long cachedId;

    DevCurrentUser(JdbcClient jdbc, @Value("${morediv.dev-user.email:dev@rijk.local}") String email) {
        this.jdbc = jdbc;
        this.email = email;
    }

    @Override
    public long id() {
        Long id = cachedId;
        if (id == null) {
            id = findOrCreate();
            cachedId = id;
        }
        return id;
    }

    private long findOrCreate() {
        // ON CONFLICT targets the unique index on lower(email), so concurrent first calls are safe.
        jdbc.sql("""
                INSERT INTO app_user (email, password_hash, display_name)
                VALUES (:email, '!dev-no-login', 'Dev user')
                ON CONFLICT ((lower(email))) DO NOTHING""")
                .param("email", email)
                .update();
        return jdbc.sql("SELECT id FROM app_user WHERE lower(email) = lower(:email)")
                .param("email", email)
                .query(Long.class)
                .single();
    }
}
