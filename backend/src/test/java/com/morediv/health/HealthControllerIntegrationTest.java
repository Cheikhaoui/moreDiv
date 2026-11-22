package com.morediv.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.morediv.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.client.RestTestClient;

/** Boots the full app against a real PostgreSQL (Testcontainers) and calls /api/health over HTTP. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class HealthControllerIntegrationTest {

    @Autowired
    RestTestClient client;

    @Test
    void healthReportsAppAndDatabaseUp() {
        var body = client.get().uri("/api/health")
                .exchange()
                .expectStatus().isOk()
                .expectBody(HealthController.HealthResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(body).isNotNull();
        assertThat(body.status()).isEqualTo("UP");
        assertThat(body.database()).isEqualTo("UP");
        assertThat(body.timestamp()).isNotNull();
    }
}
