package com.morediv.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.morediv.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DevCurrentUserTest {

    @Autowired
    JdbcClient jdbc;

    @Test
    void createsDevUserOnceAndReusesIt() {
        long first = new DevCurrentUser(jdbc, "Someone@MoreDiv.local").id();
        long second = new DevCurrentUser(jdbc, "someone@morediv.local").id();

        assertThat(second).isEqualTo(first);
        assertThat(jdbc.sql("SELECT count(*) FROM app_user WHERE lower(email) = 'someone@morediv.local'")
                .query(Long.class).single()).isEqualTo(1);
    }
}
