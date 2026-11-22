package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;

import com.morediv.TestcontainersConfiguration;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class PortfolioControllerIntegrationTest {

    @Autowired
    RestTestClient client;

    @Autowired
    PortfolioRepository repository;

    @BeforeEach
    void clean() {
        repository.deleteAll();
    }

    @Test
    void createListGetUpdateDelete() {
        var created = create(Map.of("name", " Main ", "broker", "IBKR", "baseCurrency", "EUR", "marginEnabled", true));
        assertThat(created.name()).isEqualTo("Main");
        assertThat(created.marginEnabled()).isTrue();

        assertThat(client.get().uri("/api/portfolios").exchange()
                .expectStatus().isOk()
                .expectBody(PortfolioResponse[].class).returnResult().getResponseBody())
                .extracting(PortfolioResponse::name).containsExactly("Main");

        var updated = client.put().uri("/api/portfolios/{id}", created.id())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("name", "Dividends", "baseCurrency", "USD", "marginEnabled", false))
                .exchange()
                .expectStatus().isOk()
                .expectBody(PortfolioResponse.class).returnResult().getResponseBody();
        assertThat(updated).isNotNull();
        assertThat(updated.name()).isEqualTo("Dividends");
        assertThat(updated.broker()).isNull();
        assertThat(updated.baseCurrency()).isEqualTo("USD");

        client.delete().uri("/api/portfolios/{id}", created.id()).exchange().expectStatus().isNoContent();
        client.get().uri("/api/portfolios/{id}", created.id()).exchange().expectStatus().isNotFound();
    }

    @Test
    void rejectsInvalidBodyWithFieldErrors() {
        var problem = client.post().uri("/api/portfolios")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("name", "", "baseCurrency", "euro"))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody(Map.class).returnResult().getResponseBody();

        assertThat(problem).isNotNull();
        assertThat(problem.get("detail")).isEqualTo("Validation failed");
        @SuppressWarnings("unchecked")
        var errors = (Map<String, String>) problem.get("errors");
        assertThat(errors).containsKeys("name", "baseCurrency");
    }

    @Test
    void rejectsDuplicateName() {
        create(Map.of("name", "Main", "baseCurrency", "EUR"));

        client.post().uri("/api/portfolios")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("name", "Main", "baseCurrency", "EUR"))
                .exchange()
                .expectStatus().isEqualTo(409);
    }

    @Test
    void unknownPortfolioIsNotFound() {
        client.get().uri("/api/portfolios/999999").exchange().expectStatus().isNotFound();
    }

    private PortfolioResponse create(Map<String, Object> body) {
        var response = client.post().uri("/api/portfolios")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(PortfolioResponse.class).returnResult().getResponseBody();
        assertThat(response).isNotNull();
        return response;
    }
}
