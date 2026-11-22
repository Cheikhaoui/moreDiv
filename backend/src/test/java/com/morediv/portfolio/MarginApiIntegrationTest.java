package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;

import com.morediv.TestcontainersConfiguration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class MarginApiIntegrationTest {

    private static final ParameterizedTypeReference<Map<String, Object>> OBJECT = new ParameterizedTypeReference<>() {};

    @Autowired
    RestTestClient client;

    @Autowired
    PortfolioRepository portfolios;

    @BeforeEach
    void clean() {
        portfolios.deleteAll();
    }

    @Test
    void keepsHistoryAndShowsNewestAsCurrent() {
        String base = "/api/portfolios/" + portfolio(true) + "/margin";
        assertThat(get(base).get("current")).isNull();

        post(base, entry("2026-07-01", "8000", "6"), 200);
        post(base, entry("2026-10-01", "10000", "5.83"), 200);

        var overview = get(base);
        @SuppressWarnings("unchecked")
        var current = (Map<String, Object>) overview.get("current");
        assertThat(current.get("asOf")).isEqualTo("2026-10-01");
        assertThat(current.get("amount")).isEqualTo("10000.0000");
        assertThat(current.get("annualRate")).isEqualTo("5.8300");
        assertThat(current.get("estimatedAnnualInterest")).isEqualTo("583.0000");
        assertThat((List<?>) overview.get("history")).hasSize(2);
    }

    @Test
    void sameDateReplacesEntryAndEntriesCanBeDeleted() {
        String base = "/api/portfolios/" + portfolio(true) + "/margin";
        post(base, entry("2026-10-01", "10000", "5.83"), 200);
        var corrected = post(base, entry("2026-10-01", "9500", "5.83"), 200);

        assertThat((List<?>) get(base).get("history")).hasSize(1);
        assertThat(corrected.get("amount")).isEqualTo("9500.0000");

        client.delete().uri(base + "/{id}", ((Number) corrected.get("id")).longValue())
                .exchange().expectStatus().isNoContent();
        assertThat((List<?>) get(base).get("history")).isEmpty();
    }

    @Test
    void rejectsMarginOnPortfolioWithoutMarginAndInvalidRate() {
        String noMargin = "/api/portfolios/" + portfolio(false) + "/margin";
        var problem = post(noMargin, entry("2026-10-01", "1000", "5"), 422);
        assertThat(problem.get("errors")).isEqualTo(Map.of("amount",
                "Margin is not enabled for this portfolio. Enable it under Edit first."));

        String withMargin = "/api/portfolios/" + portfolio(true) + "/margin";
        var invalid = post(withMargin, entry("2026-10-01", "-1", "150"), 400);
        @SuppressWarnings("unchecked")
        var errors = (Map<String, String>) invalid.get("errors");
        assertThat(errors).containsOnlyKeys("amount", "annualRate");
    }

    private long portfolio(boolean margin) {
        var body = post("/api/portfolios", Map.of("name", margin ? "Margin" : "Cash only", "baseCurrency", "EUR",
                "marginEnabled", margin), 201);
        return ((Number) body.get("id")).longValue();
    }

    private static Map<String, Object> entry(String asOf, String amount, String rate) {
        return Map.of("asOf", asOf, "amount", amount, "currency", "EUR", "annualRate", rate);
    }

    private Map<String, Object> post(String uri, Map<String, Object> body, int status) {
        return client.post().uri(uri).contentType(MediaType.APPLICATION_JSON).body(body)
                .exchange().expectStatus().isEqualTo(status)
                .expectBody(OBJECT).returnResult().getResponseBody();
    }

    private Map<String, Object> get(String uri) {
        return client.get().uri(uri).exchange().expectStatus().isOk()
                .expectBody(OBJECT).returnResult().getResponseBody();
    }
}
