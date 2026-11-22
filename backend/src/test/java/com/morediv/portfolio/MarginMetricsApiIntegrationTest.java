package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

import com.morediv.TestcontainersConfiguration;
import com.morediv.marketdata.MarketDataProvider;
import com.morediv.marketdata.MarketDataUnavailableException;
import com.morediv.marketdata.Quote;
import java.math.BigDecimal;
import java.time.Instant;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;

/** /margin/metrics: USD, GBP (pence) and EUR holdings plus a USD loan, all converted to a EUR base. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class MarginMetricsApiIntegrationTest {

    private static final Instant T = Instant.parse("2026-11-20T21:00:00Z");

    @Autowired
    RestTestClient client;

    @Autowired
    PortfolioRepository portfolios;

    @MockitoBean
    MarketDataProvider marketData;

    String base;

    @BeforeEach
    void portfolio() {
        portfolios.deleteAll();
        var p = post("/api/portfolios", Map.of("name", "Main", "baseCurrency", "EUR", "marginEnabled", true));
        base = "/api/portfolios/" + ((Number) p.get("id")).longValue();

        given(marketData.exchangeRate("EUR", "EUR")).willReturn(BigDecimal.ONE);
        given(marketData.exchangeRate("USD", "EUR")).willReturn(new BigDecimal("0.9112"));
        given(marketData.exchangeRate("GBP", "EUR")).willReturn(new BigDecimal("1.15"));
    }

    @Test
    void convertsEverythingToBaseCurrencyAndComputesRisk() {
        holding("KO", "USD", "10", "60");
        holding("ULVR.L", "GBP", "10", "40");
        holding("ASML.AS", "EUR", "5", "620");
        holding("BUSY", "USD", "1", "1");
        given(marketData.quote("KO")).willReturn(quote("96.99", "USD"));        // 969.90 USD = 883.7729 EUR
        given(marketData.quote("ULVR.L")).willReturn(quote("4512", "GBp"));     // 451.20 GBP = 518.88 EUR
        given(marketData.quote("ASML.AS")).willReturn(quote("1168", "EUR"));    // 5840 EUR
        given(marketData.quote("BUSY")).willThrow(new MarketDataUnavailableException("429", null));
        post(base + "/margin", Map.of("asOf", "2026-11-01", "amount", "2000", "currency", "USD", "annualRate", "5"));

        var m = get(base + "/margin/metrics");

        assertThat(m).containsEntry("baseCurrency", "EUR")
                .containsEntry("portfolioValue", "7242.6529")
                .containsEntry("loan", "1822.4000")
                .containsEntry("equity", "5420.2529")
                .containsEntry("loanToValuePercent", "25.16")
                .containsEntry("annualRate", "5.0000")
                .containsEntry("annualInterest", "91.1200")
                .containsEntry("holdingsValued", 3)
                .containsEntry("holdingsNotValued", 1);
        assertThat(m.get("cushions")).isEqualTo(List.of(
                Map.of("loanToValuePercent", "30", "maxDropPercent", "16.12"),
                Map.of("loanToValuePercent", "40", "maxDropPercent", "37.09"),
                Map.of("loanToValuePercent", "50", "maxDropPercent", "49.67")));
        assertThat(m.get("exchangeRates")).isEqualTo(List.of(
                Map.of("from", "USD", "to", "EUR", "rate", "0.9112"),
                Map.of("from", "GBP", "to", "EUR", "rate", "1.15")));
    }

    @Test
    void portfolioValueIsHoldingsMinusLoanInBaseCurrency() {
        holding("KO", "USD", "10", "60");
        holding("ASML.AS", "EUR", "5", "620");
        given(marketData.quote("KO")).willReturn(quote("96.99", "USD"));        // 883.7729 EUR
        given(marketData.quote("ASML.AS")).willReturn(quote("1168", "EUR"));    // 5840 EUR
        post(base + "/margin", Map.of("asOf", "2026-11-01", "amount", "2000", "currency", "USD", "annualRate", "5"));

        var v = get(base + "/value");

        assertThat(v).containsEntry("baseCurrency", "EUR")
                .containsEntry("holdingsValue", "6723.7729")
                .containsEntry("loan", "1822.4000")
                .containsEntry("netValue", "4901.3729")
                .containsEntry("holdingsNotValued", 0);
    }

    @Test
    void withoutLoanTheLoanIsZero() {
        holding("ASML.AS", "EUR", "5", "620");
        given(marketData.quote("ASML.AS")).willReturn(quote("1168", "EUR"));

        var m = get(base + "/margin/metrics");

        assertThat(m).containsEntry("loan", "0").containsEntry("loanToValuePercent", "0.00")
                .containsEntry("annualInterest", null).containsEntry("exchangeRates", List.of());
    }

    @Test
    void loanInACurrencyWithoutRateLeavesRiskUnknown() {
        given(marketData.exchangeRate(anyString(), org.mockito.ArgumentMatchers.eq("EUR")))
                .willThrow(new MarketDataUnavailableException("down", null));
        post(base + "/margin", Map.of("asOf", "2026-11-01", "amount", "2000", "currency", "USD", "annualRate", "5"));

        var m = get(base + "/margin/metrics");

        assertThat(m).containsEntry("loan", null).containsEntry("loanToValuePercent", null)
                .containsEntry("cushions", List.of());
    }

    private void holding(String symbol, String currency, String qty, String price) {
        post(base + "/holdings", Map.of("symbol", symbol, "currency", currency,
                "initialBuy", Map.of("tradeDate", "2026-01-10", "quantity", qty, "price", price, "fee", "0")));
    }

    private static Quote quote(String price, String currency) {
        return new Quote("X", "X", new BigDecimal(price), currency, null, null, T);
    }

    private Map<String, Object> post(String uri, Map<String, Object> body) {
        return client.post().uri(uri).contentType(MediaType.APPLICATION_JSON).body(body)
                .exchange().expectStatus().is2xxSuccessful()
                .expectBody(new ParameterizedTypeReference<Map<String, Object>>() {}).returnResult().getResponseBody();
    }

    private Map<String, Object> get(String uri) {
        return client.get().uri(uri).exchange().expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<Map<String, Object>>() {}).returnResult().getResponseBody();
    }
}
