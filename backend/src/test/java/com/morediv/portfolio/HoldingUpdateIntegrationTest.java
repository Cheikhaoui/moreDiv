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
class HoldingUpdateIntegrationTest {

    private static final ParameterizedTypeReference<Map<String, Object>> OBJECT = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST = new ParameterizedTypeReference<>() {};

    @Autowired
    RestTestClient client;

    @Autowired
    PortfolioRepository portfolios;

    String base;

    @BeforeEach
    void portfolio() {
        portfolios.deleteAll();
        var p = send("POST", "/api/portfolios", Map.of("name", "Main", "baseCurrency", "EUR"), 201);
        base = "/api/portfolios/" + ((Number) p.get("id")).longValue();
    }

    @Test
    void correctsSymbolAndCurrencyAndKeepsTheTrades() {
        long asml = holding("ASML", "USD", "5", "620");
        send("POST", base + "/transactions", Map.of("type", "BUY", "holdingId", asml, "tradeDate", "2026-02-01",
                "quantity", "3", "price", "650"), 201);

        var updated = send("PUT", base + "/holdings/" + asml, Map.of("symbol", "asml.as", "exchange", "Amsterdam",
                "name", "ASML Holding N.V.", "currency", "EUR", "assetType", "STOCK"), 200);

        assertThat(updated).containsEntry("symbol", "ASML.AS").containsEntry("exchange", "AMSTERDAM")
                .containsEntry("currency", "EUR").containsEntry("quantity", "8").containsEntry("costBasis", "5050.0000");
        // The trades now carry the new currency label; their numbers are unchanged.
        var trades = list(base + "/transactions");
        assertThat(trades).hasSize(2).allSatisfy(t -> assertThat(t).containsEntry("currency", "EUR"));
        assertThat(trades).extracting(t -> t.get("price")).containsExactlyInAnyOrder("620.00000000", "650.00000000");
    }

    @Test
    void cannotRenameToASymbolAlreadyHeld() {
        holding("KO", "USD", "1", "60");
        long pep = holding("PEP", "USD", "1", "150");

        var problem = send("PUT", base + "/holdings/" + pep, Map.of("symbol", "KO", "currency", "USD"), 409);

        assertThat((String) problem.get("detail")).contains("already has KO");
    }

    private long holding(String symbol, String currency, String qty, String price) {
        var h = send("POST", base + "/holdings", Map.of("symbol", symbol, "currency", currency,
                "initialBuy", Map.of("tradeDate", "2026-01-10", "quantity", qty, "price", price)), 201);
        return ((Number) h.get("id")).longValue();
    }

    private Map<String, Object> send(String method, String uri, Map<String, Object> body, int status) {
        var spec = method.equals("PUT") ? client.put().uri(uri) : client.post().uri(uri);
        return spec.contentType(MediaType.APPLICATION_JSON).body(body)
                .exchange().expectStatus().isEqualTo(status)
                .expectBody(OBJECT).returnResult().getResponseBody();
    }

    private List<Map<String, Object>> list(String uri) {
        return client.get().uri(uri).exchange().expectStatus().isOk()
                .expectBody(LIST).returnResult().getResponseBody();
    }
}
