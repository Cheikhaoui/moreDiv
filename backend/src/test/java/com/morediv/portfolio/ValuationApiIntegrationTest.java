package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.morediv.TestcontainersConfiguration;
import com.morediv.marketdata.DividendEvent;
import com.morediv.marketdata.MarketDataProvider;
import com.morediv.marketdata.MarketDataUnavailableException;
import com.morediv.marketdata.Quote;
import com.morediv.marketdata.UnknownSymbolException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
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

/** /holdings/valuations with the market-data provider mocked: every status, and the GBp -> GBP conversion. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class ValuationApiIntegrationTest {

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
        var p = post("/api/portfolios", Map.of("name", "Main", "baseCurrency", "EUR"));
        base = "/api/portfolios/" + ((Number) p.get("id")).longValue();
    }

    @Test
    void valuesEachOpenHoldingAndExplainsWhatCouldNotBeValued() {
        holding("KO", "USD", "10", "60", "1");          // cost 601
        holding("ASML", "EUR", "5", "620", "2");        // old-style symbol: resolves to the USD listing
        holding("ULVR.L", "GBP", "10", "40", "0");      // London, quoted in pence
        holding("GONE", "USD", "1", "1", "0");
        holding("BUSY", "USD", "1", "1", "0");

        given(marketData.quote("KO")).willReturn(quote("KO", "96.99", "USD"));
        given(marketData.quote("ASML")).willReturn(quote("ASML", "1350.10", "USD"));
        given(marketData.quote("ULVR.L")).willReturn(quote("ULVR.L", "4512", "GBp"));
        given(marketData.quote("GONE")).willThrow(new UnknownSymbolException("GONE"));
        given(marketData.quote("BUSY")).willThrow(new MarketDataUnavailableException("429", null));

        var bySymbol = valuationsBySymbol();

        assertThat(bySymbol.get("KO")).containsEntry("status", "OK")
                .containsEntry("price", "96.99")
                .containsEntry("marketValue", "969.9000")
                .containsEntry("unrealizedGain", "368.9000")
                .containsEntry("unrealizedGainPercent", "61.38");
        assertThat(bySymbol.get("ULVR.L")).containsEntry("status", "OK")
                .containsEntry("price", "45.12")              // 4512 pence = 45.12 GBP
                .containsEntry("marketValue", "451.2000");
        assertThat(bySymbol.get("ASML")).containsEntry("status", "CURRENCY_MISMATCH").containsEntry("marketValue", null);
        assertThat((String) bySymbol.get("ASML").get("message")).contains("ASML.AS");
        assertThat(bySymbol.get("GONE")).containsEntry("status", "UNKNOWN_SYMBOL");
        assertThat(bySymbol.get("BUSY")).containsEntry("status", "UNAVAILABLE");
    }

    @Test
    void addsDividendsReceivedSinceTheFirstBuy() {
        long ko = holding("KO", "USD", "10", "60", "1");                    // bought 2026-01-10, cost 601
        post(base + "/transactions", Map.of("type", "BUY", "holdingId", ko, "tradeDate", "2026-05-01",
                "quantity", "10", "price", "70"));                          // cost now 1301
        holding("ULVR.L", "GBP", "10", "40", "0");
        given(marketData.quote("KO")).willReturn(quote("KO", "96.99", "USD"));
        given(marketData.quote("ULVR.L")).willReturn(quote("ULVR.L", "4512", "GBp"));
        given(marketData.dividends("KO", LocalDate.parse("2026-01-10"))).willReturn(List.of(
                new DividendEvent(LocalDate.parse("2026-03-13"), new BigDecimal("0.53"), "USD"),   // 10 shares
                new DividendEvent(LocalDate.parse("2026-06-12"), new BigDecimal("0.53"), "USD"))); // 20 shares
        given(marketData.dividends("ULVR.L", LocalDate.parse("2026-01-10"))).willReturn(List.of(
                new DividendEvent(LocalDate.parse("2026-02-19"), new BigDecimal("37.06"), "GBp"))); // pence

        var bySymbol = valuationsBySymbol();

        assertThat(bySymbol.get("KO"))
                .containsEntry("marketValue", "1939.8000")
                .containsEntry("dividendsReceived", "15.9000")        // 5.30 + 10.60
                .containsEntry("valuePlusDividends", "1955.7000")
                .containsEntry("totalReturn", "654.7000")             // 638.80 unrealized + 15.90
                .containsEntry("totalReturnPercent", "50.32");
        assertThat((List<?>) bySymbol.get("KO").get("dividends")).hasSize(2);
        assertThat(bySymbol.get("ULVR.L")).containsEntry("dividendsReceived", "3.7060"); // 10 x 37.06p
    }

    @Test
    void closedPositionsAreNotValued() {
        long ko = holding("KO", "USD", "10", "60", "0");
        post(base + "/transactions", Map.of("type", "SELL", "holdingId", ko, "tradeDate", "2026-02-01",
                "quantity", "10", "price", "70"));

        assertThat(get(base + "/holdings/valuations")).isEmpty();
    }

    private Map<String, Map<String, Object>> valuationsBySymbol() {
        Map<Long, String> symbols = get(base + "/holdings").stream()
                .collect(Collectors.toMap(h -> ((Number) h.get("id")).longValue(), h -> (String) h.get("symbol")));
        return get(base + "/holdings/valuations").stream()
                .collect(Collectors.toMap(v -> symbols.get(((Number) v.get("holdingId")).longValue()), Function.identity()));
    }

    private long holding(String symbol, String currency, String qty, String price, String fee) {
        var h = post(base + "/holdings", Map.of("symbol", symbol, "currency", currency,
                "initialBuy", Map.of("tradeDate", "2026-01-10", "quantity", qty, "price", price, "fee", fee)));
        return ((Number) h.get("id")).longValue();
    }

    private static Quote quote(String symbol, String price, String currency) {
        return new Quote(symbol, symbol, new BigDecimal(price), currency, null, null, T);
    }

    private Map<String, Object> post(String uri, Map<String, Object> body) {
        return client.post().uri(uri).contentType(MediaType.APPLICATION_JSON).body(body)
                .exchange().expectStatus().is2xxSuccessful()
                .expectBody(new ParameterizedTypeReference<Map<String, Object>>() {}).returnResult().getResponseBody();
    }

    private List<Map<String, Object>> get(String uri) {
        return client.get().uri(uri).exchange().expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() {}).returnResult().getResponseBody();
    }
}
