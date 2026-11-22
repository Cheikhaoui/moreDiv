package com.morediv.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.morediv.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DevCurrentUserTest {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    void createsDevUserOnceAndReusesIt() {
        long first = devUser("Someone@MoreDiv.local").id();
        long second = devUser("someone@morediv.local").id();

        assertThat(second).isEqualTo(first);
        assertThat(count("someone@morediv.local")).isEqualTo(1);
    }

    /**
     * Regression: after a restart the first call often comes from a read-only service method
     * (e.g. listing portfolios). Postgres rejects any INSERT there, even ON CONFLICT DO NOTHING.
     */
    @Test
    void worksInsideReadOnlyTransactionForExistingAndNewUser() {
        long existing = devUser("existing@morediv.local").id();

        var readOnly = new TransactionTemplate(transactionManager);
        readOnly.setReadOnly(true);

        Long sameAgain = readOnly.execute(status -> devUser("existing@morediv.local").id());
        Long created = readOnly.execute(status -> devUser("brand-new@morediv.local").id());

        assertThat(sameAgain).isEqualTo(existing);
        assertThat(created).isNotNull().isNotEqualTo(existing);
        assertThat(count("brand-new@morediv.local")).isEqualTo(1);
    }

    private DevCurrentUser devUser(String email) {
        return new DevCurrentUser(jdbc, transactionManager, email);
    }

    private long count(String email) {
        return jdbc.sql("SELECT count(*) FROM app_user WHERE lower(email) = :e")
                .param("e", email).query(Long.class).single();
    }
}
