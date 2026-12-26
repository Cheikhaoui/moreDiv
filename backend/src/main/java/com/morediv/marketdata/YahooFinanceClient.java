package com.morediv.marketdata;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Yahoo Finance via its public but <b>unofficial</b> JSON endpoints. Yahoo may change or block these at
 * any time and they are not covered by an API agreement: acceptable for a personal app only. We identify
 * ourselves honestly, cache results, and never try to get around rate limits or blocks.
 */
@Component
class YahooFinanceClient implements MarketDataProvider {

    /** Only instruments a dividend portfolio can hold; drops futures, options, indices, currencies. */
    private static final Set<String> SUPPORTED_TYPES = Set.of("EQUITY", "ETF", "MUTUALFUND");
    private static final int MAX_RESULTS = 8;

    // Prices arrive as JSON floats; read them as BigDecimal so no double rounding ever touches them.
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private final RestClient http;
    private final TtlCache<String, List<InstrumentMatch>> searchCache;
    private final TtlCache<String, Quote> quoteCache;
    private final TtlCache<String, List<DividendEvent>> dividendCache;
    private final Clock clock;

    @Autowired
    YahooFinanceClient(@Value("${morediv.marketdata.yahoo.base-url:https://query2.finance.yahoo.com}") String baseUrl) {
        this(RestClient.builder().requestFactory(requestFactory()), baseUrl, Clock.systemUTC());
    }

    /** For tests: pass a builder bound to MockRestServiceServer and a fixed clock. */
    YahooFinanceClient(RestClient.Builder builder, String baseUrl, Clock clock) {
        this.http = builder
                .baseUrl(baseUrl)
                .defaultHeader("User-Agent", "morediv-personal-app/0.1")
                .defaultHeader("Accept", "application/json")
                .build();
        this.searchCache = new TtlCache<>(Duration.ofMinutes(10), 500, clock);
        this.quoteCache = new TtlCache<>(Duration.ofMinutes(1), 500, clock);
        // Dividends are announced weeks ahead and change rarely: a few hours is fresh enough.
        this.dividendCache = new TtlCache<>(Duration.ofHours(6), 500, clock);
        this.clock = clock;
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        return factory;
    }

    @Override
    public List<InstrumentMatch> search(String query) {
        String q = query.strip();
        return searchCache.get(q.toLowerCase(Locale.ROOT), () -> parseSearch(get(
                "/v1/finance/search?q={q}&quotesCount=15&newsCount=0&listsCount=0", null, q)));
    }

    @Override
    public Quote quote(String symbol) {
        String s = symbol.strip().toUpperCase(Locale.ROOT);
        return quoteCache.get(s, () -> parseQuote(s, get("/v8/finance/chart/{symbol}?range=1d&interval=1d", s, s)));
    }

    /** Monthly bars keep the response small; the dividend events are complete at any interval. */
    @Override
    public List<DividendEvent> dividends(String symbol, LocalDate from) {
        String s = symbol.strip().toUpperCase(Locale.ROOT);
        long period1 = from.atStartOfDay(ZoneOffset.UTC).toEpochSecond();
        long period2 = clock.instant().getEpochSecond();
        return dividendCache.get(s + "|" + from, () -> parseDividends(s, get(
                "/v8/finance/chart/{symbol}?period1={p1}&period2={p2}&interval=1mo&events=div", s, s, period1, period2)));
    }

    /**
     * Reads events.dividends. The map keys are bar dates; the real ex-date is each event's "date"
     * (seconds), converted to a day in the exchange's time zone.
     */
    static List<DividendEvent> parseDividends(String symbol, JsonNode root) {
        JsonNode result = root.path("chart").path("result");
        if (!result.isArray() || result.isEmpty()) {
            throw new UnknownSymbolException(symbol);
        }
        JsonNode meta = result.get(0).path("meta");
        String currency = text(meta, "currency");
        ZoneId zone;
        try {
            String tz = text(meta, "exchangeTimezoneName");
            zone = tz == null ? ZoneOffset.UTC : ZoneId.of(tz);
        } catch (RuntimeException e) {
            zone = ZoneOffset.UTC;
        }
        var events = new ArrayList<DividendEvent>();
        for (JsonNode d : result.get(0).path("events").path("dividends")) {
            JsonNode amount = d.get("amount");
            JsonNode date = d.get("date");
            if (amount == null || !amount.isNumber() || date == null || !date.canConvertToLong()) {
                continue;
            }
            LocalDate exDate = Instant.ofEpochSecond(date.longValue()).atZone(zone).toLocalDate();
            events.add(new DividendEvent(exDate, amount.decimalValue(), currency));
        }
        events.sort(Comparator.comparing(DividendEvent::exDate));
        return List.copyOf(events);
    }

    /** Yahoo lists currency pairs as symbols: "USDEUR=X" is the price of 1 USD in EUR. */
    @Override
    public BigDecimal exchangeRate(String from, String to) {
        String f = from.strip().toUpperCase(Locale.ROOT);
        String t = to.strip().toUpperCase(Locale.ROOT);
        if (f.equals(t)) {
            return BigDecimal.ONE;
        }
        Quote quote = quote(f + t + "=X");
        if (!t.equalsIgnoreCase(quote.currency()) || quote.price().signum() <= 0) {
            throw new MarketDataUnavailableException("Unexpected rate for " + f + "/" + t + ": " + quote.price()
                    + " " + quote.currency(), null);
        }
        return quote.price();
    }

    private JsonNode get(String uriTemplate, String symbolForErrors, Object... uriVariables) {
        try {
            String body = http.get().uri(uriTemplate, uriVariables).retrieve().body(String.class);
            return JSON.readTree(body == null ? "" : body);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND && symbolForErrors != null) {
                throw new UnknownSymbolException(symbolForErrors);
            }
            throw new MarketDataUnavailableException("Yahoo Finance answered " + e.getStatusCode().value(), e);
        } catch (RestClientException | JacksonException e) {
            throw new MarketDataUnavailableException("Yahoo Finance could not be reached or read", e);
        }
    }

    static List<InstrumentMatch> parseSearch(JsonNode root) {
        var matches = new ArrayList<InstrumentMatch>();
        for (JsonNode q : root.path("quotes")) {
            String type = text(q, "quoteType");
            String symbol = text(q, "symbol");
            if (symbol == null || type == null || !SUPPORTED_TYPES.contains(type)) {
                continue;
            }
            String name = firstNonNull(text(q, "longname"), text(q, "shortname"), symbol);
            matches.add(new InstrumentMatch(symbol, name, text(q, "exchange"), text(q, "exchDisp"), type));
            if (matches.size() == MAX_RESULTS) {
                break;
            }
        }
        return List.copyOf(matches);
    }

    static Quote parseQuote(String symbol, JsonNode root) {
        JsonNode result = root.path("chart").path("result");
        if (!result.isArray() || result.isEmpty()) {
            throw new UnknownSymbolException(symbol);
        }
        JsonNode meta = result.get(0).path("meta");
        JsonNode price = meta.get("regularMarketPrice");
        if (price == null || !price.isNumber()) {
            throw new UnknownSymbolException(symbol);
        }
        JsonNode time = meta.get("regularMarketTime");
        return new Quote(
                firstNonNull(text(meta, "symbol"), symbol),
                firstNonNull(text(meta, "longName"), text(meta, "shortName"), symbol),
                price.decimalValue(),
                text(meta, "currency"),
                text(meta, "exchangeName"),
                text(meta, "fullExchangeName"),
                time != null && time.canConvertToLong() ? Instant.ofEpochSecond(time.longValue()) : null,
                text(meta, "instrumentType"));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    @SafeVarargs
    private static <T> T firstNonNull(T... values) {
        for (T v : values) {
            if (v != null) {
                return v;
            }
        }
        return null;
    }
}
