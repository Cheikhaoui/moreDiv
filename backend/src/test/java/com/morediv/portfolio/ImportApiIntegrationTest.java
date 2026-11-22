package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;

import com.morediv.TestcontainersConfiguration;
import com.morediv.marketdata.InstrumentMatch;
import com.morediv.marketdata.MarketDataProvider;
import com.morediv.statement.ExtractedTrade;
import com.morediv.statement.StatementExtraction;
import com.morediv.statement.StatementReader;
import com.morediv.statement.StatementReaderUnavailableException;
import com.morediv.statement.UnsupportedDocumentException;
import java.util.HashMap;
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
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;

import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.LinkedMultiValueMap;

/** Import flow with the AI reader and Yahoo mocked: preview matching/warnings, all-or-nothing commit. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class ImportApiIntegrationTest {

    private static final ParameterizedTypeReference<Map<String, Object>> OBJECT = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST = new ParameterizedTypeReference<>() {};

    @Autowired
    RestTestClient client;

    @Autowired
    PortfolioRepository portfolios;

    @MockitoBean
    StatementReader reader;

    @MockitoBean
    MarketDataProvider marketData;

    String base;
    long ko;

    @BeforeEach
    void portfolioWithKo() {
        portfolios.deleteAll();
        var p = post("/api/portfolios", Map.of("name", "Main", "baseCurrency", "EUR"), 201);
        base = "/api/portfolios/" + ((Number) p.get("id")).longValue();
        var h = post(base + "/holdings", Map.of("symbol", "KO", "currency", "USD",
                "initialBuy", Map.of("tradeDate", "2026-01-10", "quantity", "10", "price", "60", "fee", "1")), 201);
        ko = ((Number) h.get("id")).longValue();
    }

    @Test
    void previewMatchesHoldingsFlagsDuplicatesAndSuggestsSymbols() {
        given(reader.read(any())).willReturn(new StatementExtraction(List.of(
                trade("2026-01-10", "BUY", "KO", "10", "60", "USD"),       // already imported
                trade("2026-02-03", "BUY", "KO", "5", "62.5", "USD"),
                trade("2026-03-01", "BUY", "HSBA", "160", "1302", "GBX")), // new: Yahoo suggests HSBA.L
                List.of("Skipped 2 dividend lines")));
        given(marketData.search("HSBA")).willReturn(List.of(new InstrumentMatch("HSBA.L", "HSBC Holdings plc", "LSE", "London", "EQUITY")));

        var preview = upload();

        assertThat(preview.get("notes")).isEqualTo(List.of("Skipped 2 dividend lines"));
        @SuppressWarnings("unchecked")
        var rows = (List<Map<String, Object>>) preview.get("rows");
        assertThat(rows.get(0)).containsEntry("duplicate", true).containsEntry("holdingId", (int) ko);
        assertThat(rows.get(1)).containsEntry("duplicate", false).containsEntry("symbol", "KO")
                .containsEntry("quantity", "5").containsEntry("price", "62.5");
        assertThat(rows.get(2)).containsEntry("holdingId", null).containsEntry("symbol", "HSBA.L")
                .containsEntry("name", "HSBC Holdings plc").containsEntry("currency", "GBP").containsEntry("priceCurrency", "GBX");
        @SuppressWarnings("unchecked")
        var warnings = (List<String>) rows.get(2).get("warnings");
        assertThat(warnings).containsExactly(
                "New holding: symbol HSBA.L suggested from HSBA. Please check it.");
    }

    @Test
    void commitCreatesHoldingsAndTradesInDateOrder() {
        // Sell listed before its buy: the import applies rows by date, so it still works.
        var result = post(base + "/imports", Map.of("rows", List.of(
                row("2026-04-01", "SELL", null, "HSBA.L", "GBP", "60", "1350", "GBX"),
                row("2026-03-01", "BUY", null, "HSBA.L", "GBP", "160", "1302", "GBX"),
                row("2026-02-03", "BUY", ko, "KO", "USD", "5", "62.5", null))), 200);

        assertThat(result).containsEntry("transactionsImported", 3).containsEntry("holdingsCreated", 1);
        var bySymbol = holdings();
        assertThat(bySymbol.get("HSBA.L")).containsEntry("quantity", "100").containsEntry("currency", "GBP");
        assertThat(bySymbol.get("KO")).containsEntry("quantity", "15");
    }

    @Test
    void oneBadRowImportsNothing() {
        var problem = post(base + "/imports", Map.of("rows", List.of(
                row("2026-03-01", "BUY", null, "ULVR.L", "GBP", "10", "4500", "GBX"),
                row("2026-03-02", "SELL", ko, "KO", "USD", "50", "70", null))), 422); // only 10 KO held

        @SuppressWarnings("unchecked")
        var errors = (Map<String, String>) problem.get("errors");
        assertThat(errors).containsOnlyKeys("rows[1]");
        assertThat(errors.get("rows[1]"))
                .startsWith("Row 2 (SELL KO on 2026-03-02):").endsWith("Nothing was imported.");
        assertThat(holdings()).containsOnlyKeys("KO"); // ULVR.L was rolled back
        assertThat(holdings().get("KO")).containsEntry("quantity", "10");
    }

    @Test
    void unreadableFileAndMissingAiAreExplained() {
        given(reader.read(any())).willThrow(new UnsupportedDocumentException("This file type is not supported."));
        var unreadable = uploadExpecting(422);
        assertThat(unreadable.get("errors")).isEqualTo(Map.of("file", "This file type is not supported."));

        // willThrow(..).given(..) form: calling reader.read() to re-stub would throw the first exception.
        willThrow(new StatementReaderUnavailableException("AI import is not set up.", null)).given(reader).read(any());
        assertThat(uploadExpecting(503)).containsEntry("detail", "AI import is not set up.");
    }

    private Map<String, Object> upload() {
        given(marketData.search(anyString())).willAnswer(inv -> inv.getArgument(0).equals("HSBA")
                ? List.of(new InstrumentMatch("HSBA.L", "HSBC Holdings plc", "LSE", "London", "EQUITY")) : List.of());
        return uploadExpecting(200);
    }

    private Map<String, Object> uploadExpecting(int status) {
        var body = new LinkedMultiValueMap<String, Object>();
        body.add("file", new ByteArrayResource("date,symbol\n".getBytes()) {
            @Override
            public String getFilename() {
                return "trades.csv";
            }
        });
        return client.post().uri(base + "/imports/preview").contentType(MediaType.MULTIPART_FORM_DATA).body(body)
                .exchange().expectStatus().isEqualTo(status)
                .expectBody(OBJECT).returnResult().getResponseBody();
    }

    private Map<String, Map<String, Object>> holdings() {
        return client.get().uri(base + "/holdings").exchange().expectStatus().isOk()
                .expectBody(LIST).returnResult().getResponseBody().stream()
                .collect(Collectors.toMap(h -> (String) h.get("symbol"), Function.identity()));
    }

    private static ExtractedTrade trade(String date, String type, String symbol, String qty, String price, String unit) {
        return new ExtractedTrade(date, type, symbol, null, null, null, qty, price, unit, null, null, "line", null);
    }

    private static Map<String, Object> row(String date, String type, Long holdingId, String symbol, String currency,
                                           String qty, String price, String priceCurrency) {
        var row = new HashMap<String, Object>(Map.of("tradeDate", date, "type", type, "symbol", symbol,
                "currency", currency, "quantity", qty, "price", price));
        if (holdingId != null) row.put("holdingId", holdingId);
        if (priceCurrency != null) row.put("priceCurrency", priceCurrency);
        return row;
    }

    private Map<String, Object> post(String uri, Map<String, Object> body, int status) {
        return client.post().uri(uri).contentType(MediaType.APPLICATION_JSON).body(body)
                .exchange().expectStatus().isEqualTo(status)
                .expectBody(OBJECT).returnResult().getResponseBody();
    }
}
