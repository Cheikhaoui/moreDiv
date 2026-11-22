package com.morediv.marketdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.morediv.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;

/** The HTTP contract of /api/marketdata, with the provider replaced by a Mockito mock. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class MarketDataControllerTest {

    @Autowired
    RestTestClient client;

    @MockitoBean
    MarketDataProvider provider;

    @Test
    void searchReturnsMatches() {
        given(provider.search("asml")).willReturn(List.of(
                new InstrumentMatch("ASML.AS", "ASML Holding N.V.", "AMS", "Amsterdam", "EQUITY")));

        var body = client.get().uri("/api/marketdata/search?q=asml").exchange()
                .expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() {}).returnResult().getResponseBody();

        assertThat(body).singleElement().satisfies(m -> {
            assertThat(m.get("symbol")).isEqualTo("ASML.AS");
            assertThat(m.get("exchangeName")).isEqualTo("Amsterdam");
        });
    }

    @Test
    void quotePriceIsADecimalString() {
        given(provider.quote("KO")).willReturn(new Quote("KO", "The Coca-Cola Company", new BigDecimal("96.99"), "USD",
                "NYQ", "NYSE", Instant.parse("2026-11-21T21:00:00Z")));

        var body = client.get().uri("/api/marketdata/quote/KO").exchange()
                .expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<Map<String, Object>>() {}).returnResult().getResponseBody();

        assertThat(body).containsEntry("price", "96.99").containsEntry("currency", "USD")
                .containsEntry("marketTime", "2026-11-21T21:00:00Z");
    }

    @Test
    void mapsProviderErrorsAndRejectsBadInput() {
        given(provider.quote("NOPE")).willThrow(new UnknownSymbolException("NOPE"));
        given(provider.search("ko")).willThrow(new MarketDataUnavailableException("429", null));

        client.get().uri("/api/marketdata/quote/NOPE").exchange().expectStatus().isNotFound();
        client.get().uri("/api/marketdata/search?q=ko").exchange().expectStatus().isEqualTo(503);
        client.get().uri("/api/marketdata/search?q=").exchange().expectStatus().isBadRequest();
        client.get().uri("/api/marketdata/quote/{s}", "bad symbol!").exchange().expectStatus().isBadRequest();
    }
}
