package com.morediv.advisor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.anthropic.core.JsonValue;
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

    private static final GoalResponse GOALS = new GoalResponse("Live off dividends by 2040", new BigDecimal("1500.0000"),
            LocalDate.of(2040, 1, 1), new BigDecimal("500.0000"), RiskTolerance.LOW, new BigDecimal("20.00"),
            "No tobacco or weapons", Instant.now());

    private final AdvisorTools tools = mock(AdvisorTools.class);
    private final ClaudeInvestmentAdvisor advisor = new ClaudeInvestmentAdvisor("", tools, JsonMapper.builder().build());

    @Test
    void requestHasTheToolsTheGoalsAndTheHistory() {
        var c = conversation(List.of(
                new InvestmentAdvisor.Turn(AdvisorMessage.Role.USER, "Hi"),
                new InvestmentAdvisor.Turn(AdvisorMessage.Role.ASSISTANT, "Hello")));

        var raw = ClaudeInvestmentAdvisor.params(c).build();

        assertThat(raw.model().asString()).isEqualTo("claude-opus-5-5");
        assertThat(raw.tools().orElseThrow()).extracting(t -> t.betaTool().orElseThrow().name())
                .containsExactly("get_portfolio", "get_stock_info", "search_stocks", "simulate_purchase");
        assertThat(raw.messages()).hasSize(3); // history + the question
        String system = raw.system().orElseThrow().string().orElseThrow();
        assertThat(system).contains("Never calculate")
                .contains("Today is 2026-11-22")
                .contains("Target monthly dividend income: 1500.0000 EUR")
                .contains("Maximum loan-to-value: 20.00 %")
                .contains("Preferences and exclusions: No tobacco or weapons");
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
        assertThat(failed.content().orElseThrow().string()).contains("Unknown symbol NOPE.");
    }

    @Test
    void withoutApiKeyItFailsBeforeAnyCall() {
        assertThat(advisor.available()).isFalse();
        assertThatThrownBy(() -> advisor.reply(conversation(List.of())))
                .isInstanceOf(AdvisorException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY");
    }

    private static InvestmentAdvisor.Conversation conversation(List<InvestmentAdvisor.Turn> history) {
        return new InvestmentAdvisor.Conversation(1, "Main", "EUR", GOALS, history, "What should I buy?",
                LocalDate.of(2026, 11, 22));
    }

    private static BetaToolUseBlock use(String name, Map<String, Object> input) {
        return BetaToolUseBlock.builder().id("toolu_" + name).name(name).input(JsonValue.from(input)).build();
    }
}
