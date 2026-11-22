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

/** Holdings, transactions and cash over HTTP. Responses are read as raw JSON maps to check decimals are strings. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class LedgerApiIntegrationTest {

    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<Map<String, Object>> OBJECT = new ParameterizedTypeReference<>() {};

    @Autowired
    RestTestClient client;

    @Autowired
    PortfolioRepository portfolios;

    long portfolioId;
    String base;

    @BeforeEach
    void portfolio() {
        portfolios.deleteAll();
        portfolioId = ((Number) post("/api/portfolios", Map.of("name", "Main", "baseCurrency", "EUR"), 201).get("id")).longValue();
        base = "/api/portfolios/" + portfolioId;
    }

    @Test
    void buySellDepositProducePositionAndCash() {
        long ko = holding("ko", "USD");

        post(base + "/transactions", Map.of("type", "DEPOSIT", "tradeDate", "2026-01-02", "amount", "1000", "currency", "USD"), 201);
        var buy = post(base + "/transactions", trade("BUY", ko, "2026-01-10", "10", "60", "1"), 201);
        var sell = post(base + "/transactions", trade("SELL", ko, "2026-02-10", "4", "70", "1"), 201);

        assertThat(buy.get("amount")).isEqualTo("-601.0000");   // server-computed, decimal as string
        assertThat(buy.get("symbol")).isEqualTo("KO");
        assertThat(sell.get("amount")).isEqualTo("279.0000");

        var position = get(base + "/holdings").getFirst();
        assertThat(position.get("symbol")).isEqualTo("KO");
        assertThat(position.get("quantity")).isEqualTo("6");
        assertThat(position.get("costBasis")).isEqualTo("360.6000");      // 601 * 6/10
        assertThat(position.get("averageCost")).isEqualTo("60.10000000");
        assertThat(position.get("realizedGain")).isEqualTo("38.6000");   // 279 - 240.4

        assertThat(get(base + "/cash")).containsExactly(Map.of("currency", "USD", "balance", "678.0000"));
        assertThat(get(base + "/transactions")).extracting(t -> t.get("type")).containsExactly("SELL", "BUY", "DEPOSIT");
    }

    @Test
    void withdrawalBeyondCashGivesNegativeBalance() {
        post(base + "/transactions", Map.of("type", "WITHDRAWAL", "tradeDate", "2026-01-02", "amount", "250.5"), 201);

        assertThat(get(base + "/cash")).containsExactly(Map.of("currency", "EUR", "balance", "-250.5000"));
    }

    @Test
    void rejectsOversellWithFieldError() {
        long ko = holding("KO", "USD");
        post(base + "/transactions", trade("BUY", ko, "2026-01-10", "6", "60", "0"), 201);

        var problem = post(base + "/transactions", trade("SELL", ko, "2026-02-10", "7", "70", "0"), 422);

        assertThat(problem.get("errors")).isEqualTo(Map.of("quantity", "Cannot sell 7 on 2026-02-10: only 6 held"));
    }

    @Test
    void rejectsDeletingBuyThatLaterSellNeeds() {
        long ko = holding("KO", "USD");
        long buyId = id(post(base + "/transactions", trade("BUY", ko, "2026-01-10", "10", "60", "0"), 201));
        long sellId = id(post(base + "/transactions", trade("SELL", ko, "2026-02-10", "10", "70", "0"), 201));

        client.delete().uri(base + "/transactions/{id}", buyId).exchange().expectStatus().isEqualTo(409);

        client.delete().uri(base + "/transactions/{id}", sellId).exchange().expectStatus().isNoContent();
        client.delete().uri(base + "/transactions/{id}", buyId).exchange().expectStatus().isNoContent();
        assertThat(get(base + "/transactions")).isEmpty();
    }

    @Test
    void reportsMissingTradeFieldsAndForeignHolding() {
        var missing = post(base + "/transactions", Map.of("type", "BUY", "tradeDate", "2026-01-10"), 422);
        assertThat(errors(missing)).containsOnlyKeys("holdingId", "quantity", "price");

        long otherPortfolio = id(post("/api/portfolios", Map.of("name", "Other", "baseCurrency", "EUR"), 201));
        long foreign = id(post("/api/portfolios/" + otherPortfolio + "/holdings", Map.of("symbol", "KO", "currency", "USD"), 201));
        var problem = post(base + "/transactions", trade("BUY", foreign, "2026-01-10", "1", "1", "0"), 422);
        assertThat(errors(problem)).containsOnlyKeys("holdingId");
    }

    @Test
    void rejectsDuplicateHoldingAndDeletesHoldingWithItsTransactions() {
        long ko = holding("KO", "USD");
        post(base + "/holdings", Map.of("symbol", "ko", "currency", "USD"), 409);
        post(base + "/transactions", trade("BUY", ko, "2026-01-10", "1", "50", "0"), 201);

        client.delete().uri(base + "/holdings/{id}", ko).exchange().expectStatus().isNoContent();

        assertThat(get(base + "/holdings")).isEmpty();
        assertThat(get(base + "/transactions")).isEmpty();
    }

    @Test
    void createsHoldingWithInitialBuyInOneRequest() {
        var created = post(base + "/holdings", Map.of("symbol", "ASML", "exchange", "AEX", "currency", "EUR",
                "initialBuy", Map.of("tradeDate", "2026-01-12", "quantity", "5", "price", "620", "fee", "2")), 201);

        assertThat(created.get("quantity")).isEqualTo("5");
        assertThat(created.get("costBasis")).isEqualTo("3102.0000");
        assertThat(get(base + "/transactions")).singleElement()
                .satisfies(t -> {
                    assertThat(t.get("type")).isEqualTo("BUY");
                    assertThat(t.get("amount")).isEqualTo("-3102.0000");
                });
        assertThat(get(base + "/cash")).containsExactly(Map.of("currency", "EUR", "balance", "-3102.0000"));
    }

    @Test
    void invalidInitialBuyCreatesNothing() {
        var problem = post(base + "/holdings", Map.of("symbol", "ASML", "currency", "EUR",
                "initialBuy", Map.of("tradeDate", "2026-01-12", "quantity", "0")), 400);

        assertThat(errors(problem)).containsKeys("initialBuy.quantity", "initialBuy.price");
        assertThat(get(base + "/holdings")).isEmpty();
    }

    @Test
    void londonPricesMayBeEnteredInPence() {
        // 160 HSBC at 1,302 pence, fee £3: stored in pounds
        var hsbc = post(base + "/holdings", Map.of("symbol", "HSBA.L", "currency", "GBP", "initialBuy",
                Map.of("tradeDate", "2026-01-10", "quantity", "160", "price", "1302", "fee", "3", "priceCurrency", "GBX")), 201);

        assertThat(hsbc.get("averageCost")).isEqualTo("13.03875000"); // (2083.20 + 3) / 160
        assertThat(hsbc.get("costBasis")).isEqualTo("2086.2000");

        var sell = post(base + "/transactions", Map.of("type", "SELL", "holdingId", id(hsbc), "tradeDate", "2026-02-10",
                "quantity", "10", "price", "1400", "priceCurrency", "GBX"), 201);
        assertThat(sell.get("price")).isEqualTo("14.00000000");
        assertThat(sell.get("amount")).isEqualTo("140.0000");

        var wrongUnit = post(base + "/transactions", Map.of("type", "BUY", "holdingId", id(hsbc), "tradeDate", "2026-02-10",
                "quantity", "1", "price", "13", "priceCurrency", "EUR"), 422);
        assertThat(errors(wrongUnit)).containsEntry("priceCurrency", "must be GBP or GBX (pence)");
    }

    @Test
    void unknownPortfolioIsNotFound() {
        client.get().uri("/api/portfolios/999999/holdings").exchange().expectStatus().isNotFound();
    }

    private long holding(String symbol, String currency) {
        return id(post(base + "/holdings", Map.of("symbol", symbol, "currency", currency, "assetType", "STOCK"), 201));
    }

    private static Map<String, Object> trade(String type, long holdingId, String date, String qty, String price, String fee) {
        return Map.of("type", type, "holdingId", holdingId, "tradeDate", date, "quantity", qty, "price", price, "fee", fee);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> errors(Map<String, Object> problem) {
        return (Map<String, String>) problem.get("errors");
    }

    private static long id(Map<String, Object> body) {
        return ((Number) body.get("id")).longValue();
    }

    private Map<String, Object> post(String uri, Map<String, Object> body, int expectedStatus) {
        return client.post().uri(uri).contentType(MediaType.APPLICATION_JSON).body(body)
                .exchange()
                .expectStatus().isEqualTo(expectedStatus)
                .expectBody(OBJECT).returnResult().getResponseBody();
    }

    private List<Map<String, Object>> get(String uri) {
        return client.get().uri(uri).exchange()
                .expectStatus().isOk()
                .expectBody(LIST).returnResult().getResponseBody();
    }
}
