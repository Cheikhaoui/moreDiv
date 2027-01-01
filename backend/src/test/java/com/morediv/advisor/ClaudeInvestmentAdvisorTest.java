package com.morediv.advisor;

import com.morediv.ai.AiModel;
import com.morediv.ai.AiModelChoice;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.anthropic.core.JsonValue;
import com.anthropic.models.beta.messages.BetaCitationsWebSearchResultLocation;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaServerToolUseBlock;
import com.anthropic.models.beta.messages.BetaTextBlock;
import com.anthropic.models.beta.messages.BetaTextCitation;
import com.anthropic.models.beta.messages.BetaToolUseBlock;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** No network: checks the request we would send and how tool calls are answered. */
class ClaudeInvestmentAdvisorTest {

    private static final ProfileResponse PROFILE = new ProfileResponse(RiskTolerance.LOW, new BigDecimal("20.00"),
            new BigDecimal("500.0000"), "EUR", "No tobacco or weapons",
            new PortfolioLimits(new BigDecimal("10"), new BigDecimal("12"), null, null, null, null, new BigDecimal("40")),
            Instant.now());
    /** For all portfolios. */
    private static final GoalResponse INCOME = new GoalResponse(1, null, "Live off dividends by 2040",
            new BigDecimal("1500.0000"), "EUR", LocalDate.of(2040, 1, 1), Instant.now());
    /** For portfolio 1 only. */
    private static final GoalResponse HOUSE = new GoalResponse(2, 1L, "Keep 20000 EUR available for a house in 2028",
            null, "EUR", LocalDate.of(2028, 6, 1), Instant.now());

    private final AdvisorTools tools = mock(AdvisorTools.class);
    private final ClaudeInvestmentAdvisor advisor = new ClaudeInvestmentAdvisor("", tools, JsonMapper.builder().build(), new AiModelChoice(), true, "");

    @Test
    void requestHasTheToolsTheGoalsAndTheHistory() {
        var c = conversation(List.of(
                new InvestmentAdvisor.Turn(AdvisorMessage.Role.USER, "Hi"),
                new InvestmentAdvisor.Turn(AdvisorMessage.Role.ASSISTANT, "Hello")));

        var raw = ClaudeInvestmentAdvisor.params(c, ClaudeInvestmentAdvisor.WebSearch.OFF).build();

        assertThat(raw.model().asString()).isEqualTo("claude-opus-5-6"); // the default option
        assertThat(raw.outputConfig().orElseThrow().effort().orElseThrow().asString()).isEqualTo("medium");
        assertThat(raw.fallbacks()).isPresent();
        assertThat(raw.tools().orElseThrow()).extracting(t -> t.betaTool().orElseThrow().name())
                .containsExactly("get_portfolio", "get_stock_info", "search_stocks", "simulate_purchase");
        assertThat(raw.messages()).hasSize(3); // history + the question
        String system = raw.system().orElseThrow().string().orElseThrow();
        assertThat(system).contains("Never calculate")
                .contains("Today is 2026-11-22")
                .contains("Risk tolerance: LOW")
                .contains("Maximum loan-to-value (for every portfolio): 20.00 %")
                .contains("Monthly contribution (new money each month, all portfolios together): 500.0000 EUR")
                .contains("Preferences and exclusions: No tobacco or weapons")
                .contains("- Max one single stock: 10 %\n- Max one ETF or fund: 12 %\n"
                        + "- Max any one currency other than the main one: 40 %")
                .contains("<goals_for_all_portfolios>\n<goal>\nObjective: Live off dividends by 2040\n"
                        + "Target monthly dividend income: 1500.0000 EUR")
                .contains("<goals_for_this_portfolio_only>\n<goal>\nObjective: Keep 20000 EUR available for a house in 2028");
    }

    @Test
    void toolCallsRunJavaAndErrorsGoBackToClaude() {
        given(tools.search("unilever")).willReturn(List.of());
        given(tools.stockInfo(eq("NOPE"), any())).willThrow(new ToolException("Unknown symbol NOPE."));

        var ok = advisor.run(use("search_stocks", Map.of("query", "unilever")), conversation(List.of()));
        var failed = advisor.run(use("get_stock_info", Map.of("symbol", "NOPE")), conversation(List.of()));

        assertThat(ok.toolUseId()).isEqualTo("toolu_search_stocks");
        assertThat(ok.isError()).isEmpty();
        assertThat(ok.content().orElseThrow().string()).contains("[]");
        assertThat(failed.isError()).contains(true);
        assertThat(failed.content().orElseThrow().string().orElseThrow()).contains("Unknown symbol NOPE.");
    }

    @Test
    void overallRequestHasAllPortfoliosAndTheirGoals() {
        var params = ClaudeInvestmentAdvisor.params(overall(), ClaudeInvestmentAdvisor.WebSearch.OFF).build();

        assertThat(params.tools().orElseThrow()).extracting(t -> t.betaTool().orElseThrow().name())
                .containsExactly("get_all_portfolios", "get_stock_info", "search_stocks", "simulate_purchase");
        assertThat(params.tools().orElseThrow().get(3).toString()).contains("portfolioId");
        String system = params.system().orElseThrow().string().orElseThrow();
        assertThat(system).contains("all of the user's portfolios")
                .contains("<portfolio id=\"1\" name=\"Main\" baseCurrency=\"EUR\">")
                .contains("<portfolio id=\"2\" name=\"US\" baseCurrency=\"USD\">")
                .contains("<investor_profile>\nNot set.")
                .contains("<portfolio id=\"2\" name=\"US\" baseCurrency=\"USD\">\n</portfolio>");
    }

    @Test
    void portfolioToolGetsTheSharedAndOwnGoalsAndTheProfileLimit() {
        advisor.run(use("get_portfolio", Map.of()), conversation(List.of()));

        org.mockito.Mockito.verify(tools).portfolio(1, List.of(INCOME, HOUSE), new BigDecimal("20.00"),
                LocalDate.of(2026, 11, 22));
    }

    @Test
    void overallSimulationOnlyAcceptsTheUsersPortfolios() {
        given(tools.simulatePurchase(eq(2L), any(), eq("KO"), eq("500"), eq(false), any())).willReturn(null);

        var ok = advisor.run(use("simulate_purchase",
                Map.of("portfolioId", 2, "symbol", "KO", "amount", "500", "fundedWithLoan", false)), overall());
        var foreign = advisor.run(use("simulate_purchase",
                Map.of("portfolioId", 99, "symbol", "KO", "amount", "500", "fundedWithLoan", false)), overall());
        var wrongTool = advisor.run(use("get_portfolio", Map.of()), overall());

        assertThat(ok.isError()).isEmpty();
        assertThat(foreign.isError()).contains(true);
        assertThat(foreign.content().orElseThrow().string().orElseThrow()).contains("Unknown portfolioId 99");
        assertThat(wrongTool.isError()).contains(true);
    }

    @Test
    void webSearchIsAddedWithOrWithoutALimit() {
        var unlimited = ClaudeInvestmentAdvisor.params(conversation(List.of()),
                ClaudeInvestmentAdvisor.WebSearch.of(true, "")).build().tools().orElseThrow();
        var limited = ClaudeInvestmentAdvisor.params(conversation(List.of()),
                ClaudeInvestmentAdvisor.WebSearch.of(true, "5")).build().tools().orElseThrow();

        assertThat(unlimited).hasSize(5);
        var search = unlimited.getLast().webSearchTool20260209().orElseThrow();
        assertThat(search.maxUses()).isEmpty();
        assertThat(limited.getLast().webSearchTool20260209().orElseThrow().maxUses()).contains(5L);
    }

    @Test
    void answerJoinsCitedTextAndListsSourcesOnce() {
        var url = "https://www.allianz.com/en/investor_relations/results.html";
        List<BetaContentBlock> content = List.of(
                BetaContentBlock.ofText(BetaTextBlock.builder().text("Let me check the latest results.").citations(List.of()).build()),
                BetaContentBlock.ofServerToolUse(BetaServerToolUseBlock.builder().id("srvtoolu_1")
                        .name(BetaServerToolUseBlock.Name.WEB_SEARCH).input(JsonValue.from(Map.of("query", "Allianz Q3 2026"))).build()),
                BetaContentBlock.ofText(BetaTextBlock.builder().text("Allianz reported ").citations(List.of()).build()),
                BetaContentBlock.ofText(BetaTextBlock.builder().text("record Q3 operating profit").citations(List.of(
                        cite(url, "Allianz Q3 2026 results"), cite(url, "Allianz Q3 2026 results"))).build()),
                BetaContentBlock.ofText(BetaTextBlock.builder().text(".").citations(List.of()).build()));

        assertThat(ClaudeInvestmentAdvisor.answer(content)).isEqualTo("""
                Let me check the latest results.

                Allianz reported record Q3 operating profit.

                **Sources**
                - [Allianz Q3 2026 results](<https://www.allianz.com/en/investor_relations/results.html>)""");
    }

    private static BetaTextCitation cite(String url, String title) {
        return BetaTextCitation.ofWebSearchResultLocation(BetaCitationsWebSearchResultLocation.builder()
                .url(url).title(title).citedText("...").encryptedIndex("x").build());
    }

    @Test
    void buyPlanRequestAddsItsInstructionsAndTheSubmitTool() {
        var params = ClaudeInvestmentAdvisor.params(overall(), ClaudeInvestmentAdvisor.WebSearch.OFF, true).build();

        assertThat(params.tools().orElseThrow()).extracting(t -> t.betaTool().orElseThrow().name())
                .containsExactly("get_all_portfolios", "get_stock_info", "search_stocks", "submit_buy_plan");
        assertThat(params.tools().orElseThrow().get(3).toString()).contains("buys").contains("amount")
                .contains("reason").contains("explanation");
        assertThat(params.system().orElseThrow().string().orElseThrow())
                .contains("all of the user's portfolios").contains("buy plan for this month").contains("never borrow more")
                .contains("Weights are always of all portfolios together").contains("add to stocks and ETFs already owned first");
        // A chat has no plan tool.
        assertThat(ClaudeInvestmentAdvisor.params(overall(), ClaudeInvestmentAdvisor.WebSearch.OFF).build().tools()
                .orElseThrow()).extracting(t -> t.betaTool().orElseThrow().name()).doesNotContain("submit_buy_plan");
    }

    @Test
    void buyPlanWithoutApiKeyFailsBeforeAnyCall() {
        assertThatThrownBy(() -> advisor.planBuys(overall(), (plan, evidence) -> plan))
                .isInstanceOf(AdvisorException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY");
    }

    @Test
    void withoutApiKeyItFailsBeforeAnyCall() {
        assertThat(advisor.available()).isFalse();
        assertThatThrownBy(() -> advisor.reply(conversation(List.of())))
                .isInstanceOf(AdvisorException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY");
    }

    private static InvestmentAdvisor.Conversation conversation(List<InvestmentAdvisor.Turn> history) {
        return new InvestmentAdvisor.Conversation(List.of(new InvestmentAdvisor.PortfolioContext(1, "Main", "EUR", List.of(HOUSE))),
                false, PROFILE, List.of(INCOME), history, "What should I buy?", LocalDate.of(2026, 11, 22));
    }

    private static InvestmentAdvisor.Conversation overall() {
        return new InvestmentAdvisor.Conversation(List.of(
                new InvestmentAdvisor.PortfolioContext(1, "Main", "EUR", List.of(HOUSE)),
                new InvestmentAdvisor.PortfolioContext(2, "US", "USD", List.of())),
                true, null, List.of(INCOME), List.of(), "Compare my portfolios", LocalDate.of(2026, 11, 22));
    }


    @Test
    void theChosenModelSetsModelAndEffortAndHaikuGetsNoFallback() {
        var fable = ClaudeInvestmentAdvisor.params(overall(), ClaudeInvestmentAdvisor.WebSearch.OFF, true, AiModel.BEST).build();
        assertThat(fable.model().asString()).isEqualTo("claude-fable-5-2");
        assertThat(fable.outputConfig().orElseThrow().effort().orElseThrow().asString()).isEqualTo("high");
        assertThat(fable.fallbacks()).isPresent();

        var haiku = ClaudeInvestmentAdvisor.params(overall(), ClaudeInvestmentAdvisor.WebSearch.OFF, false, AiModel.ECONOMY).build();
        assertThat(haiku.model().asString()).isEqualTo("claude-haiku-5-5");
        assertThat(haiku.fallbacks()).isEmpty(); // Haiku has no server-side fallback
    }

    private static BetaToolUseBlock use(String name, Map<String, Object> input) {
        return BetaToolUseBlock.builder().id("toolu_" + name).name(name).input(JsonValue.from(input)).build();
    }
}
