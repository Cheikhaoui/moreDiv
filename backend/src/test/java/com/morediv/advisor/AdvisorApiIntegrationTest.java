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
        jdbc.update("delete from saved_buy_plan"); // kept when the portfolio goes (portfolio_id SET NULL)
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
    void theModelChosenInTheHeaderIsSavedWithTheAnswerAndUnknownOptionsAreRejected() {
        send("POST", "/api/advisor/goals", sharedGoal());
        given(advisor.reply(any())).willReturn("Cheap answer", "Default answer");

        var cheap = client.post().uri(base + "/advisor/sessions").header("X-AI-Model", "ECONOMY")
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("content", "Hi"))
                .exchange().expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<Map<String, Object>>() {}).returnResult().getResponseBody();
        var standard = send("POST", base + "/advisor/sessions", Map.of("content", "Hi again"));

        @SuppressWarnings("unchecked")
        var cheapMessages = (List<Map<String, Object>>) cheap.get("messages");
        assertThat(cheapMessages).extracting(m -> m.get("model")).containsExactly(null, "Claude Haiku 5.5");
        @SuppressWarnings("unchecked")
        var standardMessages = (List<Map<String, Object>>) standard.get("messages");
        assertThat(standardMessages.get(1).get("model")).isEqualTo("Claude Opus 5.6");

        client.post().uri(base + "/advisor/sessions").header("X-AI-Model", "claude-fable-5-2")
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("content", "Hi"))
                .exchange().expectStatus().isBadRequest();
        org.mockito.BDDMockito.then(advisor).should(org.mockito.Mockito.times(2)).reply(any()); // not for the rejected one
    }

    @Test
    void theModelOptionsAreListedWithTheDefaultMarked() {
        var options = client.get().uri("/api/ai/models").exchange().expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() {}).returnResult().getResponseBody();
        assertThat(options).extracting(o -> o.get("id"))
                .containsExactly("ECONOMY", "BALANCED", "STANDARD", "BEST");
        assertThat(options).filteredOn(o -> Boolean.TRUE.equals(o.get("isDefault"))).extracting(o -> o.get("model"))
                .containsExactly("Claude Opus 5.6");
        assertThat(options.getFirst().get("outputPricePerMillion")).isEqualTo("0.50");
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

    // ---- Buy plan ----

    @Test
    void buyPlanBudgetBorrowsUpToTheTargetBelowTheMaximum() {
        mainWithKoAndLoan();
        send("PUT", "/api/advisor/profile", Map.of("riskTolerance", "MEDIUM", "maxLoanToValuePercent", "40", "currency", "EUR"));

        var b = send("POST", "/api/advisor/buy-plan/budget", Map.of("portfolioId", portfolioId, "cash", "3000", "useMargin", true));

        // value 6300, loan 2000 (31.75 %), target 40 - 5 = 35 %: (0.35 x 9300 - 2000) / 0.65 = 1930.769
        assertThat(b).containsEntry("loanToValuePercent", "31.75")
                .containsEntry("targetLoanToValuePercent", "35.00")
                .containsEntry("loanRoom", "1930.76")
                .containsEntry("budget", "4930.76")
                .containsEntry("loanToValueAtFullBudgetPercent", "35.00");
        var cashOnly = send("POST", "/api/advisor/buy-plan/budget", Map.of("portfolioId", portfolioId, "cash", "3000", "useMargin", false));
        assertThat(cashOnly).containsEntry("loanRoom", "0.00").containsEntry("budget", "3000.00");
        var atTarget = send("POST", "/api/advisor/buy-plan/budget",
                Map.of("portfolioId", portfolioId, "cash", "100", "useMargin", true, "targetLoanToValuePercent", "30"));
        assertThat(atTarget).containsEntry("loanRoom", "0.00");
        assertThat((List<?>) atTarget.get("notes")).anySatisfy(n -> assertThat((String) n).contains("already at or above"));
    }

    @Test
    void buyPlanBudgetRejectsATargetAboveTheMaximumAndBorrowsNothingWithoutMargin() {
        send("PUT", "/api/advisor/profile", profile()); // max 25 %
        client.post().uri("/api/advisor/buy-plan/budget").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("portfolioId", portfolioId, "cash", "1000", "useMargin", true, "targetLoanToValuePercent", "30"))
                .exchange().expectStatus().isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT)
                .expectBody().jsonPath("$.errors.targetLoanToValuePercent").exists();
        client.post().uri("/api/advisor/buy-plan/budget").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("portfolioId", portfolioId, "cash", "0", "useMargin", false))
                .exchange().expectStatus().isBadRequest();
        client.post().uri("/api/advisor/buy-plan/budget").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("portfolioId", 999_999, "cash", "1000", "useMargin", false))
                .exchange().expectStatus().isNotFound();

        var us = send("POST", "/api/portfolios", Map.of("name", "US", "baseCurrency", "USD", "marginEnabled", false));
        given(marketData.exchangeRate("USD", "USD")).willReturn(BigDecimal.ONE);
        var b = send("POST", "/api/advisor/buy-plan/budget", Map.of("portfolioId", us.get("id"), "cash", "1000", "useMargin", true));
        assertThat(b).containsEntry("loanRoom", "0.00").containsEntry("budget", "1000.00");
        assertThat((List<?>) b.get("notes")).anySatisfy(n -> assertThat((String) n).contains("Margin is not enabled"));
    }

    @Test
    void buyPlanIsCheckedAndComputedInJavaAndBadPlansGoBackToTheAi() {
        mainWithKoAndLoan();
        send("PUT", "/api/advisor/profile", Map.of("riskTolerance", "MEDIUM", "maxLoanToValuePercent", "40", "currency", "EUR"));
        send("POST", "/api/advisor/goals", sharedGoal()); // 1000 EUR a month
        given(marketData.quote("ALV.DE")).willReturn(quote("ALV.DE", "350", "EUR"));
        given(marketData.dividends(org.mockito.ArgumentMatchers.eq("ALV.DE"), any())).willReturn(List.of(
                new DividendEvent(LocalDate.now().minusMonths(6), new BigDecimal("15.40"), "EUR")));
        var rejected = new java.util.ArrayList<String>();
        given(advisor.planBuys(any(), any())).willAnswer(inv -> {
            InvestmentAdvisor.PlanChecker<?> checker = inv.getArgument(1);
            for (var bad : List.of(
                    plan(new ToolInputs.PlannedBuy("KO", "5000", "Too much")),
                    plan(new ToolInputs.PlannedBuy("KO", "2000", "Not borrowing")),
                    plan(new ToolInputs.PlannedBuy("KO", "50", "Below one share"), new ToolInputs.PlannedBuy("ALV.DE", "4800", "x")),
                    plan(new ToolInputs.PlannedBuy("KO", "100", "a"), new ToolInputs.PlannedBuy("ko", "100", "b")))) {
                try {
                    checker.check(bad, "");
                } catch (ToolException e) {
                    rejected.add(e.getMessage());
                }
            }
            return checker.check(plan(
                    new ToolInputs.PlannedBuy("KO", "2000", "Steady dividend grower"),
                    new ToolInputs.PlannedBuy("ALV.DE", "2900", "High yield, euro income")), "");
        });

        var r = send("POST", "/api/advisor/buy-plan", Map.of("portfolioId", portfolioId, "cash", "3000", "useMargin", true));

        assertThat(rejected).hasSize(4);
        assertThat(rejected.get(0)).contains("above the budget of 4930.76 EUR");
        // Ticking "borrow" is the user's decision: at least 95 % of 4930.76 must be spent.
        assertThat(rejected.get(1)).contains("at least 4684.22 EUR").contains("loan 1930.76");
        assertThat(rejected.get(2)).contains("less than one share (63.0000 EUR)");
        assertThat(rejected.get(3)).contains("KO is in the plan twice");

        var captor = ArgumentCaptor.forClass(InvestmentAdvisor.Conversation.class);
        verify(advisor).planBuys(captor.capture(), any());
        assertThat(captor.getValue().overall()).isTrue();
        assertThat(captor.getValue().question()).contains("New cash: 3000.00 EUR")
                .contains("Loan: I decided to borrow 1930.76 EUR").contains("goes from 31.75 % to 35.00 %");

        @SuppressWarnings("unchecked")
        var buys = (List<Map<String, Object>>) r.get("buys");
        // KO: 70 USD x 0.9 = 63 EUR, 2000 / 63 -> 31 shares = 1953 EUR. ALV: 2900 / 350 -> 8 shares = 2800 EUR.
        assertThat(buys).extracting(x -> x.get("symbol"), x -> x.get("shares"), x -> x.get("cost"), x -> x.get("reason"))
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("KO", "31", "1953.00", "Steady dividend grower"),
                        org.assertj.core.groups.Tuple.tuple("ALV.DE", "8", "2800.00", "High yield, euro income"));
        assertThat(buys.get(0)).containsEntry("expectedMonthlyDividends", "4.88") // 31 x 2.10 x 0.9 = 58.59 a year
                .containsEntry("weightAfterPercent", "74.67");                      // (6300 + 1953) / 11053
        assertThat(buys.get(1)).containsEntry("expectedMonthlyDividends", "10.27") // 8 x 15.40 = 123.20 a year
                .containsEntry("dividendYieldPercent", "4.40");
        assertThat(r).containsEntry("totalCost", "4753.00")
                .containsEntry("cashUsed", "3000.00")
                .containsEntry("loanUsed", "1753.00")
                .containsEntry("loanAfter", "3753.00")
                .containsEntry("loanToValueAfterPercent", "33.95") // 3753 / 11053, below the 35 % target
                .containsEntry("extraAnnualInterest", "87.65")     // 5 % of 1753
                .containsEntry("addedMonthlyDividends", "15.15")   // (58.59 + 123.20) / 12
                .containsEntry("explanation", "Because.");
        @SuppressWarnings("unchecked")
        var goals = (List<Map<String, Object>>) r.get("goals");
        assertThat(goals).singleElement().satisfies(g -> assertThat(g)
                .containsEntry("appliesTo", "all portfolios")
                .containsEntry("incomeBefore", "15.75").containsEntry("progressBeforePercent", "1.58")
                .containsEntry("incomeAfter", "30.90").containsEntry("progressAfterPercent", "3.09"));
    }

    @Test
    void buyPlanLimitsApplyToAllPortfoliosAndTheTextMustMatchTheFigures() {
        mainWithKoAndLoan(); // Main: KO 6,300 EUR
        var big = send("POST", "/api/portfolios", Map.of("name", "Big", "baseCurrency", "EUR"));
        send("POST", "/api/portfolios/" + big.get("id") + "/holdings", Map.of("symbol", "VGWD.DE", "currency", "EUR",
                "assetType", "ETF", "initialBuy", Map.of("tradeDate", "2025-01-10", "quantity", "1000", "price", "80", "fee", "0")));
        given(marketData.quote("VGWD.DE")).willReturn(quote("VGWD.DE", "90", "EUR")); // 90,000: together 96,300
        given(marketData.quote("ALV.DE")).willReturn(quote("ALV.DE", "350", "EUR"));
        given(marketData.dividends(org.mockito.ArgumentMatchers.eq("ALV.DE"), any())).willReturn(List.of(
                new DividendEvent(LocalDate.now().minusMonths(6), new BigDecimal("15.40"), "EUR")));
        // 10 % per stock; from 4 % yield a stock is high-yield, then 2.5 %. ALV yields 4.40 %, KO 3 %.
        send("PUT", "/api/advisor/profile", Map.of("riskTolerance", "MEDIUM", "maxLoanToValuePercent", "40", "currency", "EUR",
                "limits", Map.of("maxStockPercent", "10", "maxHighYieldStockPercent", "2.5", "highYieldFromPercent", "4",
                        "maxFundPercent", "12")));
        var messages = new java.util.ArrayList<String>();
        given(advisor.planBuys(any(), any())).willAnswer(inv -> {
            InvestmentAdvisor.PlanChecker<?> checker = inv.getArgument(1);
            var first = plan(new ToolInputs.PlannedBuy("KO", "2000", "Add to KO"), new ToolInputs.PlannedBuy("ALV.DE", "2900", "Euro income"));
            for (var attempt : List.of(first,
                    // the amounts the app gave back, but with a figure that is nowhere
                    new ToolInputs.SubmitBuyPlan(List.of(new ToolInputs.PlannedBuy("KO", "2457.00", "Add to KO"),
                            new ToolInputs.PlannedBuy("ALV.DE", "2450.00", "Euro income")), "KO ends at 14.79 % of everything."))) {
                try {
                    checker.check(attempt, "");
                } catch (ToolException e) {
                    messages.add(e.getMessage());
                }
            }
            return checker.check(new ToolInputs.SubmitBuyPlan(List.of(new ToolInputs.PlannedBuy("KO", "2457.00", "Add to KO"),
                    new ToolInputs.PlannedBuy("ALV.DE", "2450.00", "Euro income, capped at 2.5 %")),
                    "KO goes from 6.54 % to 8.65 % of all portfolios."), "");
        });

        var r = send("POST", "/api/advisor/buy-plan", Map.of("portfolioId", portfolioId, "cash", "3000", "useMargin", true));

        // ALV: (350 k) / (together after) <= 2.5 % -> 7 shares; the money freed goes to KO: 31 -> 39 shares.
        assertThat(messages.get(0)).contains("ALV.DE: 8 → 7 shares").contains("above the 2.5 % limit for one high-yield stock")
                .contains("KO: 31 → 39 shares (money freed by the limits)")
                .contains("KO (stock): 39 shares, amount \"2457.00\" EUR; weight of all portfolios 6.54 % → 8.65 % (limit 10 %)");
        assertThat(messages.get(1)).contains("not in any tool result or the app's figures: 14.79 %");
        @SuppressWarnings("unchecked")
        var buys = (List<Map<String, Object>>) r.get("buys");
        assertThat(buys).extracting(x -> x.get("symbol"), x -> x.get("shares"), x -> x.get("weightNowPercent"),
                        x -> x.get("weightAfterPercent"), x -> x.get("limitPercent"), x -> x.get("highYield"))
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("KO", "39", "6.54", "8.65", "10.00", false),
                        org.assertj.core.groups.Tuple.tuple("ALV.DE", "7", "0.00", "2.42", "2.50", true));
        @SuppressWarnings("unchecked")
        var all = (Map<String, Object>) r.get("allPortfolios");
        assertThat(all).containsEntry("currency", "EUR");
    }

    @Test
    void percentagesInTheTextMustMatchANumberAtThePrecisionWritten() {
        String evidence = "{\"weightPercent\":\"11.97\",\"limit\":12,\"yield\":\"4.3400\"}";
        assertThat(BuyPlanService.unsupportedPercentages(
                "Capped at 12 %, now 11.97% (about 12%), yield 4,34 % or 4.3 %.", evidence)).isEmpty();
        assertThat(BuyPlanService.unsupportedPercentages("capped below 12 % but at 14.79 %, 4.4 %", evidence))
                .containsExactly("14.79 %", "4.4 %");
    }

    @Test
    void anEditedPlanIsPricedInJavaAndItsLimitsAreOnlyWarnings() {
        mainWithKoAndLoan();
        alv();
        send("PUT", "/api/advisor/profile", Map.of("riskTolerance", "MEDIUM", "maxLoanToValuePercent", "40", "currency", "EUR",
                "limits", Map.of("maxStockPercent", "10")));

        var r = send("POST", "/api/advisor/buy-plan/evaluate", edited(List.of(line("KO", 10, "Kept"), line("alv.de", 2, null))));

        @SuppressWarnings("unchecked")
        var buys = (List<Map<String, Object>>) r.get("buys");
        assertThat(buys).extracting(x -> x.get("symbol"), x -> x.get("shares"), x -> x.get("cost"), x -> x.get("reason"))
                .containsExactly(org.assertj.core.groups.Tuple.tuple("KO", "10", "630.00", "Kept"),
                        org.assertj.core.groups.Tuple.tuple("ALV.DE", "2", "700.00", "Added by you."));
        assertThat(r).containsEntry("totalCost", "1330.00").containsEntry("loanUsed", "0.00")
                .containsEntry("explanation", "Your own version of the plan.").containsEntry("model", null);
        // KO is already all of the portfolios: far above the 10 % limit, but the user has the last word.
        assertThat((List<?>) r.get("warnings")).anySatisfy(w -> assertThat((String) w).contains("KO would be"));

        client.post().uri("/api/advisor/buy-plan/evaluate").contentType(MediaType.APPLICATION_JSON)
                .body(edited(List.of(line("KO", 1, null), line("ko", 2, null))))
                .exchange().expectStatus().isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT)
                .expectBody().jsonPath("$.errors.buys").isEqualTo("KO is in the plan twice.");
        verify(advisor, never()).planBuys(any(), any());
    }

    @Test
    void aChallengeSendsTheUsersVersionAndNoteAndTheAiMustGiveAVerdict() {
        mainWithKoAndLoan();
        alv();
        send("PUT", "/api/advisor/profile", Map.of("riskTolerance", "MEDIUM", "maxLoanToValuePercent", "40", "currency", "EUR"));
        var rejected = new java.util.ArrayList<String>();
        given(advisor.planBuys(any(), any())).willAnswer(inv -> {
            InvestmentAdvisor.PlanChecker<?> checker = inv.getArgument(1);
            var mine = List.of(new ToolInputs.PlannedBuy("KO", "630.00", "Yours"), new ToolInputs.PlannedBuy("ALV.DE", "700.00", "Yours"));
            for (var bad : List.of(new ToolInputs.SubmitBuyPlan(mine, "No verdict."),
                    new ToolInputs.SubmitBuyPlan(List.of(new ToolInputs.PlannedBuy("KO", "4800", "x")), "Sure.", "agree"))) {
                try {
                    checker.check(bad, "");
                } catch (ToolException e) {
                    rejected.add(e.getMessage());
                }
            }
            // The user's version spends far less than 95 % of the budget: allowed, it is theirs.
            return checker.check(new ToolInputs.SubmitBuyPlan(mine, "Fine: less KO keeps you diversified.", "agree"), "");
        });

        var current = Map.<String, Object>of("request", request(), "buys", List.of(line("KO", 31, "Steady grower")),
                "explanation", "Because.");
        var r = send("POST", "/api/advisor/buy-plan/challenge", Map.of("current", current,
                "mine", edited(List.of(line("KO", 10, "Steady grower"), line("ALV.DE", 2, null))),
                "note", "Less KO please, add Allianz.",
                "discussion", List.of(Map.of("role", "USER", "content", "Why so much KO?"),
                        Map.of("role", "ASSISTANT", "content", "It grows its dividend."))));

        assertThat(rejected.get(0)).contains("Set verdict");
        assertThat(rejected.get(1)).contains("You agreed with the user's version");
        var captor = ArgumentCaptor.forClass(InvestmentAdvisor.Conversation.class);
        verify(advisor).planBuys(captor.capture(), any());
        assertThat(captor.getValue().question()).contains("I challenge your plan").contains("- KO: 31 shares (Steady grower)")
                .contains("Me: Why so much KO?").contains("You: It grows its dividend.")
                .contains("KO (stock): 10 shares, amount \"630.00\"").contains("My note: Less KO please, add Allianz.");
        assertThat(r).containsEntry("verdict", "AGREE").containsEntry("totalCost", "1330.00")
                .containsEntry("explanation", "Fine: less KO keeps you diversified.").containsEntry("model", "Claude Opus 5.6");
    }

    @Test
    void onePlanIsKeptPerMonthWithItsDiscussion() {
        mainWithKoAndLoan();
        alv();
        String month = java.time.YearMonth.now().toString();
        var discussion = List.of(Map.of("role", "USER", "content", "More Allianz?"),
                Map.of("role", "ASSISTANT", "content", "Agreed.", "model", "Claude Opus 5.6", "verdict", "AGREE"));

        send("PUT", "/api/advisor/buy-plans/current", Map.of("plan", edited(List.of(line("KO", 10, "Grower"))),
                "model", "Claude Opus 5.6", "discussion", List.of()));
        var saved = send("PUT", "/api/advisor/buy-plans/current", Map.of("plan",
                edited(List.of(line("KO", 10, "Grower"), line("ALV.DE", 3, null))), "verdict", "AGREE",
                "discussion", discussion));

        assertThat(saved).containsEntry("month", month);
        var list = client.get().uri("/api/advisor/buy-plans").exchange().expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() {}).returnResult().getResponseBody();
        assertThat(list).singleElement().satisfies(x -> assertThat(x).containsEntry("month", month)
                .containsEntry("totalCost", "1680.00").containsEntry("stocks", 2).containsEntry("portfolioName", "Main"));
        var got = get("/api/advisor/buy-plans/" + month);
        @SuppressWarnings("unchecked")
        var plan = (Map<String, Object>) got.get("plan");
        assertThat(plan).containsEntry("totalCost", "1680.00").containsEntry("verdict", "AGREE").containsEntry("model", null);
        @SuppressWarnings("unchecked")
        var entries = (List<Map<String, Object>>) got.get("discussion");
        assertThat(entries).extracting(e -> e.get("content")).containsExactly("More Allianz?", "Agreed.");

        client.delete().uri("/api/advisor/buy-plans/" + month).exchange().expectStatus().isNoContent();
        client.get().uri("/api/advisor/buy-plans/" + month).exchange().expectStatus().isNotFound();
        client.get().uri("/api/advisor/buy-plans/January").exchange().expectStatus().isBadRequest();
    }

    @Test
    @SuppressWarnings("unchecked")
    void aSavedPlanIsBoughtStockByStockIntoThePortfolioAndCanBeUndone() {
        mainWithKoAndLoan();
        alv();
        String month = java.time.YearMonth.now().toString();
        String steps = "/api/advisor/buy-plans/" + month + "/steps";
        String yesterday = LocalDate.now().minusDays(1).toString();
        send("PUT", "/api/advisor/buy-plans/current", Map.of("plan",
                edited(List.of(line("KO", 10, "Grower"), line("ALV.DE", 3, null))), "discussion", List.of()));
        assertThat(get("/api/advisor/buy-plans/" + month)).containsEntry("execution", "NOT_STARTED")
                .containsEntry("portfolioId", ((Number) portfolioId).intValue());

        // KO: fewer shares than planned, at the price really paid, yesterday.
        var afterKo = send("POST", steps, Map.of("steps", List.of(Map.of("symbol", "ko", "action", "BUY",
                "tradeDate", yesterday, "shares", "8", "price", "69.5"))));
        assertThat(afterKo).containsEntry("execution", "IN_PROGRESS");
        assertThat((List<Map<String, Object>>) afterKo.get("steps")).satisfiesExactly(
                ko -> assertThat(ko).containsEntry("symbol", "KO").containsEntry("status", "BOUGHT")
                        .containsEntry("tradeDate", yesterday).containsEntry("cost", "556.00").containsEntry("currency", "USD"),
                alv -> assertThat(alv).containsEntry("status", "TO_DO").containsEntry("shares", null));
        assertThat(quantity("KO")).isEqualTo("108");
        var buy = client.get().uri(base + "/transactions").exchange().expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() {}).returnResult().getResponseBody()
                .stream().filter(t -> ("Monthly plan · " + java.time.YearMonth.now().format(
                        java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH))).equals(t.get("note")))
                .findFirst().orElseThrow();

        // Started: the month's plan can no longer be replaced, and KO can't be bought twice.
        client.put().uri("/api/advisor/buy-plans/current").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("plan", edited(List.of(line("KO", 1, null))))).exchange().expectStatus().isEqualTo(HttpStatus.CONFLICT);
        client.post().uri(steps).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("steps", List.of(Map.of("symbol", "KO", "action", "SKIP"))))
                .exchange().expectStatus().isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        client.post().uri(steps).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("steps", List.of(Map.of("symbol", "MSFT", "action", "SKIP"))))
                .exchange().expectStatus().isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        client.post().uri(steps).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("steps", List.of(Map.of("symbol", "ALV.DE", "action", "BUY", "shares", "3"))))
                .exchange().expectStatus().isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT)
                .expectBody().jsonPath("$.errors['steps[0].price']").exists();

        // ALV.DE is new to the portfolio: buying it adds the holding, undoing removes it again.
        send("POST", steps, Map.of("steps", List.of(Map.of("symbol", "ALV.DE", "action", "BUY",
                "tradeDate", LocalDate.now().toString(), "shares", "3", "price", "348"))));
        assertThat(get("/api/advisor/buy-plans/" + month)).containsEntry("execution", "DONE");
        assertThat(quantity("ALV.DE")).isEqualTo("3");
        var undone = client.delete().uri(steps + "/ALV.DE").exchange().expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<Map<String, Object>>() {}).returnResult().getResponseBody();
        assertThat(undone).containsEntry("execution", "IN_PROGRESS");
        assertThat(quantity("ALV.DE")).isNull();
        var skipped = send("POST", steps, Map.of("steps", List.of(Map.of("symbol", "ALV.DE", "action", "SKIP"))));
        assertThat(skipped).containsEntry("execution", "DONE");

        // Deleting the BUY on the portfolio page puts KO back to do.
        client.delete().uri(base + "/transactions/" + buy.get("id")).exchange().expectStatus().isNoContent();
        assertThat(quantity("KO")).isEqualTo("100");
        var plan = get("/api/advisor/buy-plans/" + month);
        assertThat(plan).containsEntry("execution", "IN_PROGRESS");
        assertThat((List<Map<String, Object>>) plan.get("steps")).extracting(s -> s.get("status"))
                .containsExactly("TO_DO", "SKIPPED");
    }

    /** The holding's open quantity, e.g. "108"; null if the portfolio doesn't hold the symbol. */
    private String quantity(String symbol) {
        return client.get().uri(base + "/holdings").exchange().expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() {}).returnResult().getResponseBody()
                .stream().filter(h -> symbol.equals(h.get("symbol")))
                .map(h -> new BigDecimal((String) h.get("quantity")).stripTrailingZeros().toPlainString())
                .findFirst().orElse(null);
    }

    private Map<String, Object> request() {
        return Map.of("portfolioId", portfolioId, "cash", "3000", "useMargin", true);
    }

    private Map<String, Object> edited(List<Map<String, Object>> lines) {
        return Map.of("request", request(), "buys", lines);
    }

    private static Map<String, Object> line(String symbol, long shares, String reason) {
        var m = new java.util.HashMap<String, Object>(Map.of("symbol", symbol, "shares", shares));
        m.put("reason", reason);
        return m;
    }

    private void alv() {
        given(marketData.quote("ALV.DE")).willReturn(quote("ALV.DE", "350", "EUR"));
        given(marketData.dividends(org.mockito.ArgumentMatchers.eq("ALV.DE"), any())).willReturn(List.of(
                new DividendEvent(LocalDate.now().minusMonths(6), new BigDecimal("15.40"), "EUR")));
    }

    @Test
    void buyPlanWithoutTheAiConfiguredFailsBeforeCallingIt() {
        given(advisor.available()).willReturn(false);
        client.post().uri("/api/advisor/buy-plan").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("portfolioId", portfolioId, "cash", "1000", "useMargin", false))
                .exchange().expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        verify(advisor, never()).planBuys(any(), any());
    }

    /**
     * Main: 100 KO at 70 USD (6300 EUR), a 2000 EUR loan at 5 %: loan-to-value 31.75 %. KO paid 2.10 USD over
     * the last 12 months, counted from the real today (the buy plan uses the current date).
     */
    private void mainWithKoAndLoan() {
        holding("KO", "USD", "100", "60");
        given(marketData.quote("KO")).willReturn(quote("KO", "70", "USD"));
        var today = LocalDate.now();
        given(marketData.dividends(org.mockito.ArgumentMatchers.eq("KO"), any())).willReturn(List.of(1, 4, 7, 10).stream()
                .map(m -> new DividendEvent(today.minusMonths(m), new BigDecimal("0.525"), "USD")).toList());
        post(base + "/margin", Map.of("asOf", "2026-11-01", "amount", "2000", "currency", "EUR", "annualRate", "5"));
    }

    private static ToolInputs.SubmitBuyPlan plan(ToolInputs.PlannedBuy... buys) {
        return new ToolInputs.SubmitBuyPlan(List.of(buys), "Because.");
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
