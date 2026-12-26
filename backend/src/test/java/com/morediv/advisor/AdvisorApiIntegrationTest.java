package com.morediv.advisor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.morediv.TestcontainersConfiguration;
import com.morediv.marketdata.DividendEvent;
import com.morediv.marketdata.MarketDataProvider;
import com.morediv.marketdata.Quote;
import com.morediv.portfolio.PortfolioSnapshots;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;

/** Goals, chat and the tools, with the AI and Yahoo mocked: no API credits are spent. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class AdvisorApiIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 22);

    @Autowired
    RestTestClient client;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AdvisorTools tools;

    @MockitoBean
    InvestmentAdvisor advisor;

    @MockitoBean
    MarketDataProvider marketData;

    String base;
    long portfolioId;

    @BeforeEach
    void portfolio() {
        jdbc.update("delete from portfolio");
        jdbc.update("delete from investment_goal"); // goals for all portfolios have no portfolio to cascade from
        jdbc.update("delete from investor_profile");
        jdbc.update("delete from advisor_session");
        var p = send("POST", "/api/portfolios", Map.of("name", "Main", "baseCurrency", "EUR", "marginEnabled", true));
        portfolioId = ((Number) p.get("id")).longValue();
        base = "/api/portfolios/" + portfolioId;
        given(advisor.available()).willReturn(true);
        given(marketData.exchangeRate("EUR", "EUR")).willReturn(BigDecimal.ONE);
        given(marketData.exchangeRate("USD", "EUR")).willReturn(new BigDecimal("0.9"));
    }

    @Test
    void goalsAreForAllPortfoliosOrOneAndEachPortfolioSeesThoseThatApply() {
        var us = send("POST", "/api/portfolios", Map.of("name", "US", "baseCurrency", "USD"));
        long usId = ((Number) us.get("id")).longValue();
        assertThat(get("/api/advisor")).containsEntry("profile", null).containsEntry("goals", List.of());

        var income = send("POST", "/api/advisor/goals", sharedGoal());
        send("POST", "/api/advisor/goals", Map.of("portfolioId", usId, "objective", "Grow the US account", "currency", "USD"));
        send("POST", "/api/advisor/goals", Map.of("portfolioId", portfolioId, "objective", "House deposit", "currency", "EUR"));
        long incomeId = ((Number) income.get("id")).longValue();
        send("PUT", "/api/advisor/goals/" + incomeId, Map.of("objective", "1500 EUR per month",
                "targetMonthlyIncome", "1500", "currency", "EUR"));

        assertThat(goalsOf(get("/api/advisor"))).extracting(x -> x.get("objective"))
                .containsExactly("1500 EUR per month", "Grow the US account", "House deposit");
        // Main: the shared goal first, then its own; never another portfolio's goal.
        var main = goalsOf(get(base + "/advisor"));
        assertThat(main).extracting(x -> x.get("objective")).containsExactly("1500 EUR per month", "House deposit");
        assertThat(main.getFirst()).containsEntry("portfolioId", null).containsEntry("targetMonthlyIncome", "1500.0000");

        client.delete().uri("/api/advisor/goals/" + incomeId).exchange().expectStatus().isNoContent();
        assertThat(goalsOf(get(base + "/advisor"))).extracting(x -> x.get("objective")).containsExactly("House deposit");
        client.delete().uri("/api/advisor/goals/" + incomeId).exchange().expectStatus().isNotFound();
    }

    @Test
    void theInvestorProfileIsSavedOncePerUser() {
        send("PUT", "/api/advisor/profile", profile());
        send("PUT", "/api/advisor/profile", Map.of("riskTolerance", "HIGH", "currency", "EUR", "preferences", " "));

        @SuppressWarnings("unchecked")
        var p = (Map<String, Object>) get("/api/advisor").get("profile");
        assertThat(p).containsEntry("riskTolerance", "HIGH").containsEntry("maxLoanToValuePercent", null)
                .containsEntry("preferences", null);
        assertThat(jdbc.queryForObject("select count(*) from investor_profile", Integer.class)).isEqualTo(1);
    }

    @Test
    void invalidGoalsAndProfilesAreRejected() {
        client.post().uri("/api/advisor/goals").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("objective", " ", "currency", "euro"))
                .exchange().expectStatus().isBadRequest()
                .expectBody().jsonPath("$.errors.objective").exists()
                .jsonPath("$.errors.currency").exists();
        client.put().uri("/api/advisor/profile").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("maxLoanToValuePercent", "150", "currency", "EUR"))
                .exchange().expectStatus().isBadRequest()
                .expectBody().jsonPath("$.errors.maxLoanToValuePercent").exists()
                .jsonPath("$.errors.riskTolerance").exists();
    }

    @Test
    void aGoalCannotBeForAnotherUsersPortfolio() {
        client.post().uri("/api/advisor/goals").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("portfolioId", 999_999, "objective", "Not mine", "currency", "EUR"))
                .exchange().expectStatus().isNotFound();
    }

    @Test
    void askingNeedsAGoalFirstAndDoesNotCallTheAi() {
        client.post().uri(base + "/advisor/sessions").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("content", "What should I buy?"))
                .exchange().expectStatus().isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        verify(advisor, never()).reply(any());
    }

    @Test
    void eachSessionHasItsOwnHistoryAndAlwaysTheProfileAndGoals() {
        send("PUT", "/api/advisor/profile", profile());
        send("POST", "/api/advisor/goals", sharedGoal());
        given(advisor.reply(any())).willReturn("First answer", "Second answer", "Other chat answer");

        var started = send("POST", base + "/advisor/sessions", Map.of("content", "  How is my portfolio?  "));
        long sessionId = sessionIdOf(started);
        // A goal added during the chat is used from the next question on.
        send("POST", "/api/advisor/goals", Map.of("portfolioId", portfolioId, "objective", "House deposit", "currency", "EUR"));
        var followUp = send("POST", "/api/advisor/sessions/" + sessionId + "/messages", Map.of("content", "And what to buy?"));
        send("POST", base + "/advisor/sessions", Map.of("content", "A new chat"));

        @SuppressWarnings("unchecked")
        var savedFirst = (List<Map<String, Object>>) started.get("messages");
        assertThat(savedFirst).extracting(m -> m.get("role"), m -> m.get("content"))
                .containsExactly(org.assertj.core.groups.Tuple.tuple("USER", "How is my portfolio?"),
                        org.assertj.core.groups.Tuple.tuple("ASSISTANT", "First answer"));
        assertThat(sessionIdOf(followUp)).isEqualTo(sessionId);

        var captor = ArgumentCaptor.forClass(InvestmentAdvisor.Conversation.class);
        verify(advisor, org.mockito.Mockito.times(3)).reply(captor.capture());
        var second = captor.getAllValues().get(1);
        assertThat(second.question()).isEqualTo("And what to buy?");
        assertThat(second.overall()).isFalse();
        assertThat(second.single().name()).isEqualTo("Main");
        assertThat(second.profile().riskTolerance()).isEqualTo(RiskTolerance.MEDIUM);
        assertThat(second.maxLoanToValuePercent()).isEqualByComparingTo("25");
        assertThat(second.sharedGoals()).extracting(GoalResponse::objective).containsExactly("1000 EUR per month in dividends");
        assertThat(second.single().goals()).extracting(GoalResponse::objective).containsExactly("House deposit");
        assertThat(second.history()).containsExactly(
                new InvestmentAdvisor.Turn(AdvisorMessage.Role.USER, "How is my portfolio?"),
                new InvestmentAdvisor.Turn(AdvisorMessage.Role.ASSISTANT, "First answer"));
        assertThat(captor.getAllValues().get(2).history()).isEmpty(); // a new chat starts empty

        // Most recent chat first, titled after its first question.
        assertThat(sessionsOf(get(base + "/advisor"))).extracting(x -> x.get("title"))
                .containsExactly("A new chat", "How is my portfolio?");
        assertThat((List<?>) get("/api/advisor/sessions/" + sessionId).get("messages")).hasSize(4);

        client.delete().uri("/api/advisor/sessions/" + sessionId).exchange().expectStatus().isNoContent();
        assertThat(sessionsOf(get(base + "/advisor"))).extracting(x -> x.get("title")).containsExactly("A new chat");
        client.get().uri("/api/advisor/sessions/" + sessionId).exchange().expectStatus().isNotFound();
    }

    @Test
    void aFailedAnswerSavesNothing() {
        send("POST", "/api/advisor/goals", sharedGoal());
        willThrow(new AdvisorException(HttpStatus.SERVICE_UNAVAILABLE, "AI down", null)).given(advisor).reply(any());

        client.post().uri(base + "/advisor/sessions").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("content", "Hello"))
                .exchange().expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
                .expectBody().jsonPath("$.detail").isEqualTo("AI down");
        assertThat(sessionsOf(get(base + "/advisor"))).isEmpty();
    }

    @Test
    void longFirstQuestionsAreShortenedForTheTitle() {
        assertThat(AdvisorSession.title("  Is my\n\nportfolio ok?  ")).isEqualTo("Is my portfolio ok?");
        assertThat(AdvisorSession.title("x".repeat(200))).hasSize(AdvisorSession.TITLE_LENGTH).endsWith("…");
    }

    @Test
    void portfolioToolEstimatesDividendIncomeAndGoalProgress() {
        holding("KO", "USD", "100", "60");
        given(marketData.quote("KO")).willReturn(quote("KO", "70", "USD"));
        given(marketData.dividends(anyString(), any())).willReturn(koDividends());
        post(base + "/margin", Map.of("asOf", "2026-11-01", "amount", "2000", "currency", "EUR", "annualRate", "5"));

        given(marketData.exchangeRate("EUR", "USD")).willReturn(new BigDecimal("1.111111"));

        var report = tools.portfolio(portfolioId, goal(), new BigDecimal("25"), TODAY);

        // 100 x 70 USD x 0.9 = 6300 EUR; dividends 2.10 USD per share -> 100 x 2.10 x 0.9 = 189 EUR a year
        assertThat(report.portfolio().holdingsValue()).isEqualByComparingTo("6300");
        assertThat(report.portfolio().netValue()).isEqualByComparingTo("4300");
        assertThat(report.portfolio().positions().getFirst().weightPercent()).isEqualByComparingTo("100");
        var ko = report.dividendIncome().getFirst();
        assertThat(ko.dividendPerShareLast12Months()).isEqualByComparingTo("2.10");
        assertThat(ko.yieldOnPricePercent()).isEqualTo("3.00");
        assertThat(ko.yieldOnCostPercent()).isEqualTo("3.50");
        assertThat(report.estimatedAnnualDividendIncome()).isEqualTo("189.00");
        assertThat(report.estimatedMonthlyDividendIncome()).isEqualTo("15.75");
        assertThat(report.incomeGoals()).extracting(AdvisorTools.IncomeGoalProgress::appliesTo,
                        AdvisorTools.IncomeGoalProgress::estimatedMonthlyIncome, AdvisorTools.IncomeGoalProgress::progressPercent)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("all portfolios", new BigDecimal("15.75"), new BigDecimal("1.58")), // 15.75 / 1000 EUR
                        org.assertj.core.groups.Tuple.tuple("this portfolio", new BigDecimal("17.50"), new BigDecimal("8.75"))); // 15.75 / 0.9 = 17.50 of 200 USD
        assertThat(report.notes()).anyMatch(n -> n.contains("only this portfolio's income"));
        assertThat(report.loanToValueAboveMax()).isTrue();         // 31.75 % > 25 %
    }

    @Test
    void simulatePurchaseUsesTheLiveLoanAndGoal() {
        holding("KO", "USD", "100", "60");
        given(marketData.quote("KO")).willReturn(quote("KO", "70", "USD"));
        given(marketData.dividends(anyString(), any())).willReturn(koDividends());

        var r = tools.simulatePurchase(portfolioId, new BigDecimal("25"), "ko", "1000", true, TODAY);

        assertThat(r.result().shares()).isEqualByComparingTo("15");
        assertThat(r.result().cost()).isEqualTo("945.00");
        assertThat(r.result().loanAfter()).isEqualTo("945.00");
        assertThat(r.result().loanToValueAfterPercent()).isEqualTo("13.04"); // 945 / 7245
        assertThat(r.exceedsMaxLoanToValue()).isFalse();
        assertThat(r.notes()).contains("No loan interest rate is recorded, so the interest cost is unknown.");
    }

    @Test
    void stockInfoConvertsPenceAndUnknownSymbolsBecomeToolErrors() {
        given(marketData.quote("ULVR.L")).willReturn(quote("ULVR.L", "4512", "GBp"));
        given(marketData.dividends(org.mockito.ArgumentMatchers.eq("ULVR.L"), any())).willReturn(List.of(
                new DividendEvent(LocalDate.parse("2026-02-19"), new BigDecimal("37.8"), "GBp"),
                new DividendEvent(LocalDate.parse("2026-05-07"), new BigDecimal("37.8"), "GBp")));
        given(marketData.quote("NOPE")).willThrow(new com.morediv.marketdata.UnknownSymbolException("NOPE"));

        var info = tools.stockInfo("ULVR.L", TODAY);

        assertThat(info.price()).isEqualByComparingTo("45.12");
        assertThat(info.currency()).isEqualTo("GBP");
        assertThat(info.dividendPerShareLast12Months()).isEqualByComparingTo("0.756");
        assertThat(info.dividendYieldPercent()).isEqualTo("1.68");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tools.stockInfo("nope", TODAY))
                .isInstanceOf(ToolException.class).hasMessageContaining("search_stocks");
    }

    @Test
    void overallChatSeesAllPortfoliosAndKeepsItsOwnSessions() {
        send("POST", "/api/advisor/goals", sharedGoal());
        send("POST", "/api/advisor/goals", Map.of("portfolioId", portfolioId, "objective", "House deposit", "currency", "EUR"));
        send("POST", "/api/portfolios", Map.of("name", "US", "baseCurrency", "USD", "marginEnabled", false));
        given(advisor.reply(any())).willReturn("Portfolio answer", "Overall answer", "Overall follow-up");
        send("POST", base + "/advisor/sessions", Map.of("content", "About Main"));

        var started = send("POST", "/api/advisor/sessions", Map.of("content", "Compare both"));
        send("POST", "/api/advisor/sessions/" + sessionIdOf(started) + "/messages", Map.of("content", "And now?"));

        var captor = ArgumentCaptor.forClass(InvestmentAdvisor.Conversation.class);
        verify(advisor, org.mockito.Mockito.times(3)).reply(captor.capture());
        var overall = captor.getAllValues().get(1);
        assertThat(overall.overall()).isTrue();
        assertThat(overall.history()).isEmpty(); // the portfolio chat is separate
        assertThat(overall.portfolios()).extracting(InvestmentAdvisor.PortfolioContext::name).containsExactly("Main", "US");
        assertThat(overall.sharedGoals()).hasSize(1);
        assertThat(overall.portfolios().get(0).goals()).extracting(GoalResponse::objective).containsExactly("House deposit");
        assertThat(overall.portfolios().get(1).goals()).isEmpty();
        var followUp = captor.getAllValues().get(2);
        assertThat(followUp.overall()).isTrue();
        assertThat(followUp.history()).hasSize(2);

        var overview = get("/api/advisor");
        assertThat((List<?>) overview.get("portfolios")).hasSize(2);
        assertThat(sessionsOf(overview)).extracting(x -> x.get("title")).containsExactly("Compare both");
        assertThat(sessionsOf(get(base + "/advisor"))).extracting(x -> x.get("title")).containsExactly("About Main");
    }

    @Test
    void allPortfoliosToolCombinesInTheMostCommonCurrency() {
        holding("KO", "USD", "100", "60");                               // Main (EUR): 6300 EUR
        var us = send("POST", "/api/portfolios", Map.of("name", "US", "baseCurrency", "USD"));
        long usId = ((Number) us.get("id")).longValue();
        send("POST", "/api/portfolios/" + usId + "/holdings", Map.of("symbol", "KO", "currency", "USD",
                "initialBuy", Map.of("tradeDate", "2025-01-10", "quantity", "10", "price", "60", "fee", "0")));
        var eurMain = send("POST", "/api/portfolios", Map.of("name", "Another EUR", "baseCurrency", "EUR"));
        given(marketData.exchangeRate("USD", "USD")).willReturn(BigDecimal.ONE);
        given(marketData.quote("KO")).willReturn(quote("KO", "70", "USD"));
        given(marketData.dividends(anyString(), any())).willReturn(koDividends());

        var report = tools.allPortfolios(List.of(
                new InvestmentAdvisor.PortfolioContext(portfolioId, "Main", "EUR", List.of()),
                new InvestmentAdvisor.PortfolioContext(((Number) eurMain.get("id")).longValue(), "Another EUR", "EUR", List.of()),
                new InvestmentAdvisor.PortfolioContext(usId, "US", "USD", List.of())), goal().subList(0, 1), null, TODAY);

        // EUR is used by 2 of 3 portfolios. US: 10 x 70 USD = 700 USD = 630 EUR. Total 6930 EUR.
        assertThat(report.combinedCurrency()).isEqualTo("EUR");
        assertThat(report.combined().holdingsValue()).isEqualTo("6930.00");
        assertThat(report.combined().estimatedAnnualDividendIncome()).isEqualTo("207.90"); // 189 + 21 x 0.9
        assertThat(report.stockExposure()).singleElement()
                .satisfies(e -> assertThat(e.key()).isEqualTo("KO"))
                .satisfies(e -> assertThat(e.value()).isEqualTo("6930.00"))
                .satisfies(e -> assertThat(e.weightPercent()).isEqualTo("100.00"));
        assertThat(report.portfolios()).hasSize(3);
        // Shared goal measured on the combined income: 207.90 / 12 = 17.325 -> 17.32 EUR (half-even) of 1000 EUR.
        assertThat(report.sharedIncomeGoals()).first()
                .satisfies(g -> assertThat(g.estimatedMonthlyIncome()).isEqualTo("17.32"))
                .satisfies(g -> assertThat(g.progressPercent()).isEqualTo("1.73"));
    }

    private static List<DividendEvent> koDividends() {
        return List.of(ev("2025-11-28"), ev("2026-03-13"), ev("2026-06-12"), ev("2026-09-15"));
    }

    private static DividendEvent ev(String date) {
        return new DividendEvent(LocalDate.parse(date), new BigDecimal("0.525"), "USD");
    }

    /** A shared goal in EUR and one for a single portfolio in USD. */
    private static List<GoalResponse> goal() {
        return List.of(
                new GoalResponse(1, null, "Income", new BigDecimal("1000"), "EUR", null, Instant.now()),
                new GoalResponse(2, 1L, "US income", new BigDecimal("200"), "USD", null, Instant.now()));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> goalsOf(Map<String, Object> overview) {
        return (List<Map<String, Object>>) overview.get("goals");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> sessionsOf(Map<String, Object> overview) {
        return (List<Map<String, Object>>) overview.get("sessions");
    }

    @SuppressWarnings("unchecked")
    private static long sessionIdOf(Map<String, Object> sessionMessages) {
        return ((Number) ((Map<String, Object>) sessionMessages.get("session")).get("id")).longValue();
    }

    private static Map<String, Object> sharedGoal() {
        return Map.of("objective", "1000 EUR per month in dividends", "targetMonthlyIncome", "1000", "currency", "EUR");
    }

    private static Map<String, Object> profile() {
        return Map.of("riskTolerance", "MEDIUM", "maxLoanToValuePercent", "25", "monthlyContribution", "500",
                "currency", "EUR", "preferences", "No tobacco");
    }

    private static Quote quote(String symbol, String price, String currency) {
        return new Quote(symbol, symbol + " Inc", new BigDecimal(price), currency, "X", "X", Instant.parse("2026-11-20T21:00:00Z"));
    }

    private void holding(String symbol, String currency, String qty, String price) {
        send("POST", base + "/holdings", Map.of("symbol", symbol, "currency", currency,
                "initialBuy", Map.of("tradeDate", "2025-01-10", "quantity", qty, "price", price, "fee", "0")));
    }

    private void post(String uri, Map<String, Object> body) {
        send("POST", uri, body);
    }

    private Map<String, Object> send(String method, String uri, Map<String, Object> body) {
        var spec = method.equals("PUT") ? client.put() : client.post(); // POST answers 200 or 201
        return spec.uri(uri).contentType(MediaType.APPLICATION_JSON).body(body)
                .exchange().expectStatus().is2xxSuccessful()
                .expectBody(new ParameterizedTypeReference<Map<String, Object>>() {}).returnResult().getResponseBody();
    }

    private Map<String, Object> get(String uri) {
        return client.get().uri(uri).exchange().expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<Map<String, Object>>() {}).returnResult().getResponseBody();
    }
}
