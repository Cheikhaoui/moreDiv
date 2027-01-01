package com.morediv.marketdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Parses real (trimmed) Yahoo responses recorded in src/test/resources/marketdata/yahoo. No network. */
class YahooFinanceClientTest {

    private static final String BASE = "https://yahoo.test";

    MockRestServiceServer server;
    YahooFinanceClient client;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new YahooFinanceClient(builder, BASE, Clock.fixed(Instant.parse("2026-11-22T12:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void searchKeepsStocksEtfsAndFundsAndDropsFutures() {
        server.expect(requestTo(BASE + "/v1/finance/search?q=coca%20cola&quotesCount=15&newsCount=0&listsCount=0"))
                .andExpect(header("User-Agent", "morediv-personal-app/0.1"))
                .andRespond(withSuccess(fixture("search-coca-cola.json"), MediaType.APPLICATION_JSON));

        var matches = client.search(" coca cola ");

        assertThat(matches).extracting(InstrumentMatch::type).doesNotContain("FUTURE");
        assertThat(matches.getFirst()).isEqualTo(
                new InstrumentMatch("KO", "The Coca-Cola Company", "NYQ", "NYSE", "EQUITY"));
        server.verify();
    }

    @Test
    void searchFindsEuropeanListing() {
        server.expect(requestTo(BASE + "/v1/finance/search?q=asml&quotesCount=15&newsCount=0&listsCount=0"))
                .andRespond(withSuccess(fixture("search-asml.json"), MediaType.APPLICATION_JSON));

        assertThat(client.search("asml")).contains(
                new InstrumentMatch("ASML.AS", "ASML Holding N.V.", "AMS", "Amsterdam", "EQUITY"));
    }

    @Test
    void searchResultsAreCachedPerQuery() {
        server.expect(ExpectedCount.once(), requestTo(BASE + "/v1/finance/search?q=asml&quotesCount=15&newsCount=0&listsCount=0"))
                .andRespond(withSuccess(fixture("search-asml.json"), MediaType.APPLICATION_JSON));

        client.search("asml");
        client.search("ASML "); // same query after normalizing: served from cache

        server.verify(); // fails if a second HTTP call was made
    }

    @Test
    void quoteReadsPriceAsExactDecimalWithCurrency() {
        server.expect(requestTo(BASE + "/v8/finance/chart/ASML.AS?range=1d&interval=1d"))
                .andRespond(withSuccess(fixture("chart-asml-as.json"), MediaType.APPLICATION_JSON));

        var quote = client.quote("asml.as");

        assertThat(quote.symbol()).isEqualTo("ASML.AS");
        assertThat(quote.name()).isEqualTo("ASML Holding N.V.");
        assertThat(quote.price()).isEqualByComparingTo("1168.0");
        assertThat(quote.currency()).isEqualTo("EUR");
        assertThat(quote.exchangeName()).isEqualTo("Amsterdam");
        assertThat(quote.marketTime()).isNotNull();
        assertThat(quote.instrumentType()).isEqualTo("EQUITY");
        assertThat(quote.fund()).isFalse();
    }

    @Test
    void exchangeRateReadsCurrencyPairAsExactDecimal() {
        // The URI template encodes "=" as %3D; Yahoo accepts both.
        server.expect(requestTo(BASE + "/v8/finance/chart/USDEUR%3DX?range=1d&interval=1d"))
                .andRespond(withSuccess(fixture("chart-usdeur.json"), MediaType.APPLICATION_JSON));

        assertThat(client.exchangeRate("usd", "EUR")).isEqualByComparingTo("0.9112");
        server.verify();
    }

    @Test
    void exchangeRateOfSameCurrencyIsOneWithoutAnyCall() {
        assertThat(client.exchangeRate("EUR", "eur")).isEqualByComparingTo("1");
        server.verify();
    }

    @Test
    void dividendsUseTheEventDateInTheExchangeTimeZoneAndKeepPence() {
        // period1 = 2025-01-01, period2 = the fixed clock (2026-11-22T12:00Z)
        server.expect(requestTo(BASE + "/v8/finance/chart/HSBA.L?period1=1735689600&period2=1795348800&interval=1mo&events=div"))
                .andRespond(withSuccess(fixture("chart-hsba-l-dividends.json"), MediaType.APPLICATION_JSON));

        var dividends = client.dividends("hsba.l", java.time.LocalDate.of(2025, 1, 1));

        assertThat(dividends).hasSize(4);
        assertThat(dividends.getFirst().exDate()).isEqualTo("2025-03-06");
        assertThat(dividends.getFirst().amount()).isEqualByComparingTo("27.319801");
        assertThat(dividends.getFirst().currency()).isEqualTo("GBp");
        assertThat(dividends.getLast().exDate()).isEqualTo("2025-11-06");
        // Cached: a second call makes no request (the server expects exactly one).
        client.dividends("HSBA.L", java.time.LocalDate.of(2025, 1, 1));
        server.verify();
    }

    @Test
    void unknownSymbolIsReportedAsSuch() {
        server.expect(requestTo(BASE + "/v8/finance/chart/NOPE-XYZ123?range=1d&interval=1d"))
                .andRespond(withResourceNotFound().body(fixture("chart-unknown.json")).contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.quote("NOPE-XYZ123")).isInstanceOf(UnknownSymbolException.class);
    }

    @Test
    void rateLimitingIsReportedAsUnavailableAndNotCached() {
        server.expect(ExpectedCount.twice(), requestTo(BASE + "/v1/finance/search?q=ko&quotesCount=15&newsCount=0&listsCount=0"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> client.search("ko")).isInstanceOf(MarketDataUnavailableException.class);
        assertThatThrownBy(() -> client.search("ko")).isInstanceOf(MarketDataUnavailableException.class);
        server.verify();
    }

    private static String fixture(String name) {
        try {
            return new ClassPathResource("marketdata/yahoo/" + name).getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
