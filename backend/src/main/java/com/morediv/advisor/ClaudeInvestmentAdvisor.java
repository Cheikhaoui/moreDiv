package com.morediv.advisor;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTool;
import com.anthropic.models.beta.messages.BetaToolResultBlockParam;
import com.anthropic.models.beta.messages.BetaToolUseBlock;
import com.anthropic.models.beta.messages.MessageCreateParams;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * The investment assistant on Claude (official Anthropic Java SDK). A manual tool loop: Claude asks for
 * data through the tools in {@link ToolInputs}, this class runs them in Java and sends the results back,
 * until Claude writes its answer. The API key comes only from ANTHROPIC_API_KEY (env or backend/.env).
 */
@Component
class ClaudeInvestmentAdvisor implements InvestmentAdvisor {

    private static final Logger log = LoggerFactory.getLogger(ClaudeInvestmentAdvisor.class);

    static final String MODEL = "claude-opus-5-5";
    /** Tool round trips per question; a normal answer needs 1 to 4. Stops a runaway loop from spending money. */
    static final int MAX_TOOL_ROUNDS = 8;

    static final BetaTool GET_PORTFOLIO = noInputTool(ToolInputs.GET_PORTFOLIO, ToolInputs.GET_PORTFOLIO_DESCRIPTION);
    static final BetaTool GET_ALL_PORTFOLIOS = noInputTool(ToolInputs.GET_ALL_PORTFOLIOS, ToolInputs.GET_ALL_PORTFOLIOS_DESCRIPTION);

    /** Tools with input, schemas derived from the records. Purchase simulation needs a portfolio id when overall. */
    static final List<Class<?>> PORTFOLIO_TOOLS = List.of(
            ToolInputs.GetStockInfo.class, ToolInputs.SearchStocks.class, ToolInputs.SimulatePurchase.class);
    static final List<Class<?>> OVERALL_TOOLS = List.of(
            ToolInputs.GetStockInfo.class, ToolInputs.SearchStocks.class, ToolInputs.SimulatePurchaseInPortfolio.class);

    static final String SYSTEM_PROMPT = """
            You are the investment assistant inside moreDiv, a personal app for tracking dividend stock
            portfolios (often with a margin loan at Interactive Brokers). You help the user reach the goals
            below: what to buy next, how the portfolios are doing, diversification, dividend income and margin risk.

            Numbers:
            - Never calculate. Every number you write (values, prices, yields, income, percentages, share counts,
              loan-to-value, interest) must come from a tool result, copied as given. Comparing two numbers
              ("higher", "lower") is fine. If a figure you need is not in a tool result, say you don't have it
              instead of estimating it. Use simulate_purchase for anything about buying an amount.
            - The data is live: call the portfolio tool for any question about the portfolio(s), even if it was
              discussed earlier in the chat.

            Stock ideas:
            - You may suggest candidates from your own knowledge, but check each one with get_stock_info before
              recommending it, and use search_stocks when you are unsure of the symbol.
            - Your knowledge of companies has a cutoff date and you have no news feed: say so when it matters
              (for example recent dividend cuts or results).
            - Respect the goals: risk tolerance, preferences and exclusions, and especially the maximum
              loan-to-value. Be conservative with margin: never suggest borrowing that would take the
              loan-to-value above the user's maximum, and point out when it is already above it.
            - Look at concentration (weights), sectors and currencies when judging diversification.

            Style:
            - Answer in the user's language. Be concise and concrete; use short Markdown lists or a small table
              to compare stocks or portfolios.
            - When you suggest specific buys, add one short line that this is not personal financial advice from
              a licensed adviser and the decision is theirs. Don't repeat it in every message.
            - Dividends are gross: withholding tax is not modelled. Fees are not included in simulations.
            """;

    static final String PORTFOLIO_SCOPE = """

            This chat is about one portfolio: use get_portfolio.
            """;

    static final String OVERALL_SCOPE = """

            This chat is about all of the user's portfolios together: use get_all_portfolios. Analyse each
            portfolio against its own goals and the portfolios as a whole: combined value, loan and income,
            overlap (the same stock in several portfolios), concentration and currency exposure. When suggesting
            a buy, say in which portfolio and why (goals, margin room, currency), and simulate it there.
            """;

    private final String apiKey;
    private final AdvisorTools tools;
    private final JsonMapper json;
    private volatile AnthropicClient client;

    ClaudeInvestmentAdvisor(@Value("${ANTHROPIC_API_KEY:}") String apiKey, AdvisorTools tools, JsonMapper json) {
        this.apiKey = apiKey;
        this.tools = tools;
        this.json = json;
    }

    @Override
    public boolean available() {
        return !apiKey.isBlank();
    }

    @Override
    public String reply(Conversation c) {
        if (!available()) {
            throw new AdvisorException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The assistant is not set up: put ANTHROPIC_API_KEY in backend/.env and restart the backend.", null);
        }
        var params = params(c);
        for (int round = 0; round <= MAX_TOOL_ROUNDS; round++) {
            BetaMessage response = call(params.build());
            var stop = response.stopReason().orElse(null);
            if (BetaStopReason.TOOL_USE.equals(stop)) {
                if (round == MAX_TOOL_ROUNDS) {
                    break;
                }
                // The whole assistant turn goes back (thinking blocks included), then one user turn with all results.
                params.addMessage(response);
                params.addUserMessageOfContentBlockParams(runTools(response, c));
                continue;
            }
            if (BetaStopReason.REFUSAL.equals(stop)) {
                throw new AdvisorException(HttpStatus.UNPROCESSABLE_CONTENT, "The assistant declined to answer this question.", null);
            }
            String text = text(response);
            if (text.isBlank()) {
                throw new AdvisorException(HttpStatus.BAD_GATEWAY, "The assistant returned an empty answer. Try again.", null);
            }
            if (BetaStopReason.MAX_TOKENS.equals(stop) || BetaStopReason.MODEL_CONTEXT_WINDOW_EXCEEDED.equals(stop)) {
                return text + "\n\n*(The answer was cut off because it was too long. Ask for the rest or a shorter answer.)*";
            }
            return text;
        }
        throw new AdvisorException(HttpStatus.BAD_GATEWAY,
                "The assistant needed too many steps for this question. Try asking something more specific.", null);
    }

    /** Package-private so a test can check the request without calling the API. */
    static MessageCreateParams.Builder params(Conversation c) {
        var builder = MessageCreateParams.builder()
                .model(MODEL)
                .maxTokens(16_000L)
                .system(SYSTEM_PROMPT + (c.overall() ? OVERALL_SCOPE : PORTFOLIO_SCOPE) + "\n" + context(c))
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .fallbacksDefault()
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.MEDIUM).build())
                // Automatic prompt caching: tool round trips and follow-up questions reuse the cached prefix.
                .cacheControl(BetaCacheControlEphemeral.builder().build());
        builder.addTool(c.overall() ? GET_ALL_PORTFOLIOS : GET_PORTFOLIO);
        (c.overall() ? OVERALL_TOOLS : PORTFOLIO_TOOLS).forEach(builder::addTool);
        for (var turn : c.history()) {
            if (turn.role() == AdvisorMessage.Role.USER) {
                builder.addUserMessage(turn.content());
            } else {
                builder.addAssistantMessage(turn.content());
            }
        }
        return builder.addUserMessage(c.question());
    }

    /** The date and each portfolio's goals, appended to the system prompt. Stable, so it stays cached. */
    static String context(Conversation c) {
        var sb = new StringBuilder("Today is ").append(c.today()).append(".\n");
        if (c.portfolios().isEmpty()) {
            sb.append("The user has no portfolios yet.\n");
        }
        for (var p : c.portfolios()) {
            sb.append("\n<portfolio id=\"").append(p.portfolioId()).append("\" name=\"").append(p.name())
                    .append("\" baseCurrency=\"").append(p.baseCurrency()).append("\">\n<goals>\n");
            goals(sb, p.goals(), p.baseCurrency());
            sb.append("</goals>\n</portfolio>\n");
        }
        return sb.toString();
    }

    private static void goals(StringBuilder sb, GoalResponse g, String currency) {
        if (g == null) {
            sb.append("No goals set for this portfolio.\n");
            return;
        }
        sb.append("Objective: ").append(g.objective()).append('\n');
        line(sb, "Target monthly dividend income", g.targetMonthlyIncome(), currency);
        if (g.targetDate() != null) {
            sb.append("Target date: ").append(g.targetDate()).append('\n');
        }
        line(sb, "Monthly contribution (new money each month)", g.monthlyContribution(), currency);
        sb.append("Risk tolerance: ").append(g.riskTolerance()).append('\n');
        if (g.maxLoanToValuePercent() != null) {
            sb.append("Maximum loan-to-value: ").append(g.maxLoanToValuePercent().toPlainString()).append(" %\n");
        }
        if (g.preferences() != null && !g.preferences().isBlank()) {
            sb.append("Preferences and exclusions: ").append(g.preferences()).append('\n');
        }
    }

    private static void line(StringBuilder sb, String label, BigDecimal amount, String currency) {
        if (amount != null) {
            sb.append(label).append(": ").append(amount.toPlainString()).append(' ').append(currency).append('\n');
        }
    }

    private static BetaTool noInputTool(String name, String description) {
        // The SDK can't derive a schema without properties from a class, so these are declared by hand.
        return BetaTool.builder()
                .name(name)
                .description(description)
                .inputSchema(BetaTool.InputSchema.builder().properties(BetaTool.InputSchema.Properties.builder().build()).build())
                .build();
    }

    private List<BetaContentBlockParam> runTools(BetaMessage response, Conversation c) {
        var results = new ArrayList<BetaContentBlockParam>();
        for (BetaContentBlock block : response.content()) {
            block.toolUse().ifPresent(use -> results.add(BetaContentBlockParam.ofToolResult(run(use, c))));
        }
        return results;
    }

    BetaToolResultBlockParam run(BetaToolUseBlock use, Conversation c) {
        var result = BetaToolResultBlockParam.builder().toolUseId(use.id());
        try {
            Object output = switch (use.name()) {
                case ToolInputs.GET_PORTFOLIO -> {
                    var p = singleOnly(c, use.name());
                    yield tools.portfolio(p.portfolioId(), p.goals(), c.today());
                }
                case ToolInputs.GET_ALL_PORTFOLIOS -> {
                    if (!c.overall()) {
                        throw new ToolException("Unknown tool " + use.name() + ".");
                    }
                    yield tools.allPortfolios(c.portfolios(), c.today());
                }
                case "get_stock_info" -> tools.stockInfo(use.input(ToolInputs.GetStockInfo.class).symbol(), c.today());
                case "search_stocks" -> tools.search(use.input(ToolInputs.SearchStocks.class).query());
                case "simulate_purchase" -> {
                    if (c.overall()) {
                        var in = use.input(ToolInputs.SimulatePurchaseInPortfolio.class);
                        // Only a portfolio of this conversation (the user's own), never an arbitrary id.
                        var p = c.portfolios().stream().filter(x -> x.portfolioId() == in.portfolioId()).findFirst()
                                .orElseThrow(() -> new ToolException("Unknown portfolioId " + in.portfolioId()
                                        + ". Use an id from get_all_portfolios."));
                        yield tools.simulatePurchase(p.portfolioId(), p.goals(), in.symbol(), in.amount(),
                                in.fundedWithLoan(), c.today());
                    }
                    var in = use.input(ToolInputs.SimulatePurchase.class);
                    yield tools.simulatePurchase(c.single().portfolioId(), c.single().goals(), in.symbol(), in.amount(),
                            in.fundedWithLoan(), c.today());
                }
                default -> throw new ToolException("Unknown tool " + use.name() + ".");
            };
            return result.content(json.writeValueAsString(output)).build();
        } catch (ToolException e) {
            return result.content(e.getMessage()).isError(true).build();
        } catch (RuntimeException e) { // a bug or bad input must not end the conversation
            log.warn("Advisor tool {} failed", use.name(), e);
            return result.content("The tool failed: " + e.getMessage()).isError(true).build();
        }
    }

    private static InvestmentAdvisor.PortfolioContext singleOnly(Conversation c, String tool) {
        if (c.overall()) {
            throw new ToolException("Unknown tool " + tool + ". Use get_all_portfolios.");
        }
        return c.single();
    }

    private BetaMessage call(MessageCreateParams params) {
        try {
            return client().beta().messages().create(params);
        } catch (UnauthorizedException | PermissionDeniedException e) {
            throw new AdvisorException(HttpStatus.SERVICE_UNAVAILABLE, "The Anthropic API key was rejected. Check ANTHROPIC_API_KEY.", e);
        } catch (RateLimitException e) {
            throw new AdvisorException(HttpStatus.SERVICE_UNAVAILABLE, "Too many requests to the AI right now. Wait a minute and try again.", e);
        } catch (BadRequestException e) {
            log.warn("Claude rejected the advisor request: {}", e.getMessage());
            throw new AdvisorException(HttpStatus.BAD_GATEWAY, "The AI rejected the request: " + e.getMessage(), e);
        } catch (AnthropicServiceException | AnthropicIoException e) {
            log.warn("Claude unavailable for the advisor: {}", e.getMessage());
            throw new AdvisorException(HttpStatus.SERVICE_UNAVAILABLE, "The AI service is not available right now. Try again in a minute.", e);
        }
    }

    private static String text(BetaMessage response) {
        return response.content().stream()
                .flatMap(b -> b.text().stream())
                .map(t -> t.text())
                .collect(Collectors.joining("\n\n"))
                .strip();
    }

    private AnthropicClient client() {
        AnthropicClient c = client;
        if (c == null) {
            synchronized (this) {
                if (client == null) {
                    client = AnthropicOkHttpClient.builder()
                            .apiKey(apiKey)
                            .timeout(Duration.ofMinutes(3))
                            .maxRetries(2)
                            .build();
                }
                c = client;
            }
        }
        return c;
    }
}
