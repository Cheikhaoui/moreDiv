package com.morediv.advisor;

import com.morediv.ai.AiModelChoice;
import com.morediv.auth.CurrentUser;
import com.morediv.marketdata.MarketDataProvider;
import com.morediv.marketdata.MarketDataUnavailableException;
import com.morediv.marketdata.UnknownSymbolException;
import com.morediv.portfolio.PortfolioSnapshot;
import com.morediv.portfolio.PortfolioSnapshots;
import com.morediv.shared.ApiErrors;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The monthly buy plan: Java computes the budget (new cash plus the loan room at a target loan-to-value),
 * the AI picks the stocks and explains why, and Java checks the plan and computes every figure shown: shares,
 * costs, the loan used, the loan-to-value after, dividends and goal progress. A plan above the budget or with
 * an amount below one share goes back to the AI to fix. The user can also edit a plan (priced in Java, limits
 * reported as warnings) and challenge the AI with it; {@link SavedBuyPlans} keeps the plan of each month.
 *
 * <p>Not @Transactional: the AI call takes up to a few minutes and must not hold a DB connection.
 */
@Service
class BuyPlanService {

    /** Without an explicit target, borrow up to the profile's maximum loan-to-value minus this many points. */
    static final BigDecimal DEFAULT_SAFETY_MARGIN = new BigDecimal("5");

    /**
     * A plan must spend at least this share of the budget. The budget is the user's decision (ticking "borrow"
     * means borrow); the AI chooses what to buy, not how much to invest. The rest covers round amounts.
     */
    static final BigDecimal MIN_SHARE_OF_BUDGET = new BigDecimal("0.95");

    private final PortfolioSnapshots portfolios;
    private final AdvisorService advisorService;
    private final AdvisorTools tools;
    private final MarketDataProvider marketData;
    private final InvestmentAdvisor advisor;
    private final InvestorProfileRepository profiles;
    private final CurrentUser currentUser;

    private final AiModelChoice modelChoice;

    BuyPlanService(PortfolioSnapshots portfolios, AdvisorService advisorService, AdvisorTools tools,
                   MarketDataProvider marketData, InvestmentAdvisor advisor, InvestorProfileRepository profiles,
                   CurrentUser currentUser, AiModelChoice modelChoice) {
        this.portfolios = portfolios;
        this.advisorService = advisorService;
        this.tools = tools;
        this.marketData = marketData;
        this.advisor = advisor;
        this.profiles = profiles;
        this.currentUser = currentUser;
        this.modelChoice = modelChoice;
    }

    /** The budget alone, without the AI: cheap, for the form. */
    BuyPlanBudget budget(BuyPlanRequest r) {
        return budget(r, portfolios.snapshot(r.portfolioId()), maxLoanToValue());
    }

    BuyPlanResponse plan(BuyPlanRequest r) {
        var x = setup(r, true);
        var check = new PlanCheck(x, false);
        Accepted accepted = advisor.planBuys(x.conversation().withQuestion(brief(x.budget())), check::check);
        return respond(accepted, x, modelName(), null, List.of());
    }

    /**
     * A plan as whole shares, priced and computed in Java, without the AI: the user's own version, to see its
     * figures. Limits are not enforced here, only reported as warnings: the user has the last word.
     *
     * @param model   who wrote the explanation (null: the user)
     * @param verdict the AI's verdict the explanation comes with, if any
     */
    BuyPlanResponse evaluate(BuyPlanLines lines, String model, String verdict) {
        var x = setup(lines.request(), false);
        var accepted = new PlanCheck(x, false).exact(lines);
        return respond(accepted, x, model, verdict, accepted.evaluation().violations());
    }

    /**
     * The user challenges a plan with their own version and a note. The AI reviews it and hands in either the
     * user's version (verdict AGREE, still cut to the limits) or the plan it recommends instead (DISAGREE),
     * checked exactly like a new plan.
     */
    BuyPlanResponse challenge(BuyPlanChallenge ch) {
        var x = setup(ch.mine().request(), true);
        var check = new PlanCheck(x, true);
        var mine = check.exact(ch.mine()); // also checks the user's symbols before anything is paid for
        check.acceptAsIs(mine);
        String question = challengeBrief(x.budget(), ch, check.figures(mine.evaluation(), mine.candidates()),
                mine.evaluation().violations());
        Accepted accepted = advisor.planBuys(x.conversation().withQuestion(question), check::check);
        return respond(accepted, x, modelName(), accepted.verdict(), List.of());
    }

    private String modelName() {
        return modelChoice.current().displayName();
    }

    /** Everything a plan is checked against, read once per request. */
    private record Setup(BuyPlanBudget budget, PortfolioSnapshot snapshot, InvestmentAdvisor.Conversation conversation,
                         AdvisorTools.AllPortfoliosReport report, BuyPlanCalculator.Current now,
                         BuyPlanCalculator.Account account, PortfolioLimits limits) {

        LocalDate today() {
            return conversation.today();
        }
    }

    /** @param ai whether the AI will be called (it must be set up) */
    private Setup setup(BuyPlanRequest r, boolean ai) {
        var profile = profiles.findByUserId(currentUser.id()).orElse(null);
        BigDecimal maxLtv = profile == null ? null : profile.getMaxLoanToValue();
        PortfolioLimits limits = profile == null ? PortfolioLimits.NONE : profile.getLimits();
        PortfolioSnapshot s = portfolios.snapshot(r.portfolioId()); // also checks ownership
        if (s.loan() == null) {
            throw new AdvisorException(HttpStatus.SERVICE_UNAVAILABLE, "The margin loan of \"" + s.name()
                    + "\" could not be converted to " + s.baseCurrency() + " right now. Try again later.", null);
        }
        if (ai && !advisor.available()) {
            throw new AdvisorException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The assistant is not set up: put ANTHROPIC_API_KEY in backend/.env and restart the backend.", null);
        }
        BuyPlanBudget budget = budget(r, s, maxLtv);
        var conversation = advisorService.overallConversation(List.of(), "");
        LocalDate today = conversation.today();
        // All portfolios at live prices, once: every plan the AI hands in is checked against them.
        var report = tools.allPortfolios(conversation.portfolios(), conversation.sharedGoals(), maxLtv, today);
        var now = BuyPlanCalculator.current(report.combinedCurrency(), positions(report), limits);
        var account = new BuyPlanCalculator.Account(s.holdingsValue(), s.loan(), budget.cash(), budget.budget(), maxLtv,
                rate(s.baseCurrency(), report.combinedCurrency()));
        return new Setup(budget, s, conversation, report, now, account, limits);
    }

    /** Every holding of every portfolio, in the combined currency, classified as stock or fund. */
    private List<BuyPlanCalculator.Position> positions(AdvisorTools.AllPortfoliosReport report) {
        var result = new ArrayList<BuyPlanCalculator.Position>();
        for (var r : report.portfolios()) {
            var s = r.portfolio();
            BigDecimal rate;
            try {
                rate = marketData.exchangeRate(s.baseCurrency(), report.combinedCurrency());
            } catch (UnknownSymbolException | MarketDataUnavailableException e) {
                continue; // left out of the combined totals as well (the report says so)
            }
            var income = new HashMap<String, AdvisorTools.PositionIncome>();
            r.dividendIncome().forEach(i -> income.putIfAbsent(i.symbol(), i));
            for (var p : s.positions()) {
                if (p.marketValueInBase() == null) {
                    continue;
                }
                var inc = income.get(p.symbol());
                // The user's asset type can be wrong (an ETF entered as a stock); the provider's type settles it.
                boolean fund = "ETF".equals(p.assetType()) || "FUND".equals(p.assetType()) || tools.fund(p.symbol());
                result.add(new BuyPlanCalculator.Position(p.symbol(), p.currency(),
                        fund ? BuyPlanCalculator.Kind.FUND : BuyPlanCalculator.Kind.STOCK, "REIT".equals(p.assetType()),
                        inc == null ? null : inc.yieldOnPricePercent(), p.marketValueInBase().multiply(rate),
                        inc == null || inc.estimatedAnnualIncomeInBase() == null ? null
                                : inc.estimatedAnnualIncomeInBase().multiply(rate)));
            }
        }
        return result;
    }

    private BigDecimal rate(String from, String to) {
        try {
            return marketData.exchangeRate(from, to);
        } catch (UnknownSymbolException | MarketDataUnavailableException e) {
            throw new AdvisorException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No exchange rate from " + from + " to " + to + " right now. Try again later.", e);
        }
    }

    // ---- budget -------------------------------------------------------------------------------------------

    private BuyPlanBudget budget(BuyPlanRequest r, PortfolioSnapshot s, BigDecimal maxLtv) {
        BigDecimal requested = r.targetLoanToValuePercent();
        if (requested != null && maxLtv != null && requested.compareTo(maxLtv) > 0) {
            throw ApiErrors.invalid("targetLoanToValuePercent",
                    "must not be above your maximum loan-to-value of " + maxLtv.stripTrailingZeros().toPlainString() + " %");
        }
        BigDecimal target = requested != null ? requested
                : maxLtv == null ? null : maxLtv.subtract(DEFAULT_SAFETY_MARGIN).max(BigDecimal.ZERO);
        var notes = new ArrayList<String>();
        BigDecimal room = BigDecimal.ZERO.setScale(2);
        if (r.useMargin()) {
            if (!s.marginEnabled()) {
                notes.add("Margin is not enabled for this portfolio: the plan uses cash only.");
            } else if (target == null) {
                notes.add("Set a maximum loan-to-value in your investor profile, or enter a target loan-to-value, to borrow.");
            } else if (s.loan() == null) {
                notes.add("The margin loan could not be converted to " + s.baseCurrency() + " right now: cash only.");
            } else {
                room = AdvisorCalculator.loanRoom(s.holdingsValue(), s.loan(), r.cash(), target);
                if (room.signum() == 0) {
                    notes.add("The loan-to-value is already at or above the target: no borrowing this month.");
                }
            }
        }
        if (s.holdingsNotValued() > 0) {
            notes.add(s.holdingsNotValued() + " holding(s) have no live price and are left out of the value, so the "
                    + "loan-to-value shown is on the high (safe) side.");
        }
        BigDecimal budget = AdvisorCalculator.money(r.cash().add(room));
        BigDecimal ltvAtFull = s.loan() == null ? null
                : AdvisorCalculator.percent(s.loan().add(room), s.holdingsValue().add(budget));
        return new BuyPlanBudget(s.portfolioId(), s.name(), s.baseCurrency(), s.marginEnabled(),
                AdvisorCalculator.money(r.cash()), r.useMargin(), maxLtv, target, s.holdingsValue(), s.loan(),
                s.loanToValuePercent(), s.loanAnnualRatePercent(), room, budget, ltvAtFull, List.copyOf(notes));
    }

    /** The request to the AI: everything it needs about the budget, as computed above. */
    static String brief(BuyPlanBudget b) {
        String c = " " + b.baseCurrency();
        var sb = new StringBuilder("Make my buy plan for this month.\n")
                .append("Portfolio: \"").append(b.portfolioName()).append("\" (portfolioId ").append(b.portfolioId())
                .append(", base currency ").append(b.baseCurrency()).append(").\n")
                .append("New cash: ").append(b.cash().toPlainString()).append(c).append(".\n");
        if (b.loanRoom().signum() > 0) {
            sb.append("Loan: I decided to borrow ").append(b.loanRoom().toPlainString()).append(c)
                    .append(" on top of the cash; with all of it the loan-to-value goes from ")
                    .append(b.loanToValuePercent() == null ? "0" : b.loanToValuePercent().toPlainString())
                    .append(" % to ").append(b.loanToValueAtFullBudgetPercent().toPlainString())
                    .append(" % (my target is ").append(b.targetLoanToValuePercent().toPlainString()).append(" %).\n");
        } else {
            sb.append("No borrowing this month: pay with the cash only.\n");
        }
        sb.append("Budget: up to ").append(b.budget().toPlainString()).append(c).append(" in total.\n");
        b.notes().forEach(n -> sb.append("Note: ").append(n).append('\n'));
        return sb.toString();
    }

    /** The challenge for the AI: the budget, its plan, the discussion so far, the user's version and note. */
    static String challengeBrief(BuyPlanBudget b, BuyPlanChallenge ch, String myFigures, List<String> myWarnings) {
        var sb = new StringBuilder(brief(b)).append("\nI challenge your plan.\n\nYour plan:\n");
        for (var l : ch.current().buys()) {
            sb.append("- ").append(l.symbol().toUpperCase(Locale.ROOT)).append(": ").append(l.shares()).append(" shares");
            if (l.reason() != null && !l.reason().isBlank()) {
                sb.append(" (").append(l.reason().strip()).append(')');
            }
            sb.append('\n');
        }
        if (ch.current().explanation() != null && !ch.current().explanation().isBlank()) {
            sb.append("Your explanation:\n").append(ch.current().explanation().strip()).append('\n');
        }
        if (ch.discussion() != null && !ch.discussion().isEmpty()) {
            sb.append("\nOur discussion so far:\n");
            for (var t : ch.discussion()) {
                sb.append(t.role() == BuyPlanChallenge.Role.USER ? "Me: " : "You: ").append(t.content().strip()).append('\n');
            }
        }
        sb.append("\nMy version, with the figures the app computed at live prices (the amounts in quotes buy exactly "
                + "these shares):\n").append(myFigures).append('\n');
        if (!myWarnings.isEmpty()) {
            sb.append("My version breaks: ").append(String.join(" ", myWarnings)).append('\n');
        }
        if (ch.note() != null && !ch.note().isBlank()) {
            sb.append("\nMy note: ").append(ch.note().strip()).append('\n');
        }
        sb.append("""

                Review my version honestly against my goals, profile and limits; do not just agree to please me.
                If it is sound, hand it in with submit_buy_plan using exactly my amounts above and verdict "agree",
                and say briefly why it works (the app may still cut it to the limits). If it is worse than your
                plan, say clearly what is wrong with it (which goal, limit or risk), keep what is good in it, and
                hand in the plan you recommend with verdict "disagree". Answer my note directly in the explanation.
                """);
        return sb.toString();
    }

    // ---- checking the AI's plan ---------------------------------------------------------------------------

    /** @param verdict AGREE or DISAGREE after a challenge; null otherwise */
    private record Accepted(AdvisorCalculator.Plan plan, List<AdvisorTools.PricedStock> stocks,
                            List<BuyPlanCalculator.Candidate> candidates, List<String> reasons, String explanation,
                            BuyPlanCalculator.Evaluation evaluation, String verdict) {
    }

    /**
     * Checks each plan the AI hands in, for one request. When the limits cut a plan, it goes back to the AI with
     * the amounts that fit and the real figures, so the text matches the numbers; those amounts are remembered
     * and need not reach 95 % of the budget when handed in again.
     */
    private final class PlanCheck {

        private final BuyPlanBudget b;
        private final PortfolioSnapshot s;
        private final BuyPlanCalculator.Current now;
        private final BuyPlanCalculator.Account account;
        private final PortfolioLimits limits;
        private final LocalDate today;
        /** a challenge: the AI must say whether it agrees with the user's version */
        private final boolean challenge;
        private Map<String, BigDecimal> proposed = Map.of();
        /** the user's version in a challenge: handing it in is allowed below 95 % of the budget */
        private Map<String, BigDecimal> users = Map.of();

        PlanCheck(Setup x, boolean challenge) {
            this.b = x.budget();
            this.s = x.snapshot();
            this.now = x.now();
            this.account = x.account();
            this.limits = x.limits();
            this.today = x.today();
            this.challenge = challenge;
        }

        /** The user's version may be handed in as it is, even below 95 % of the budget. */
        void acceptAsIs(Accepted mine) {
            users = shares(mine.candidates(), mine.evaluation().lines().stream().map(BuyPlanCalculator.Line::shares).toList());
        }

        /**
         * Exactly these shares, priced at live prices: nothing cut, the limits only reported (as violations).
         *
         * @throws org.springframework.web.server.ResponseStatusException 422 for an unknown symbol or a symbol twice
         */
        Accepted exact(BuyPlanLines lines) {
            var seen = new HashSet<String>();
            var stocks = new ArrayList<AdvisorTools.PricedStock>();
            var candidates = new ArrayList<BuyPlanCalculator.Candidate>();
            var shares = new ArrayList<BigDecimal>();
            var reasons = new ArrayList<String>();
            for (var l : lines.buys()) {
                String symbol = l.symbol().strip().toUpperCase(Locale.ROOT);
                if (!seen.add(symbol)) {
                    throw ApiErrors.invalid("buys", symbol + " is in the plan twice.");
                }
                AdvisorTools.PricedStock stock;
                try {
                    stock = tools.priced(symbol, s.baseCurrency(), today);
                } catch (ToolException e) {
                    throw ApiErrors.invalid("buys", e.getMessage());
                }
                BigDecimal n = BigDecimal.valueOf(l.shares());
                stocks.add(stock);
                candidates.add(candidate(stock, n));
                shares.add(n);
                reasons.add(l.reason() == null || l.reason().isBlank() ? "Added by you." : l.reason().strip());
            }
            var e = BuyPlanCalculator.evaluate(now, account, candidates, shares, limits);
            var plan = AdvisorCalculator.plan(items(stocks, candidates, shares), b.cash(), s.holdingsValue(), s.loan(),
                    s.loanAnnualRatePercent());
            String explanation = lines.explanation() == null || lines.explanation().isBlank()
                    ? "Your own version of the plan." : lines.explanation().strip();
            return new Accepted(plan, List.copyOf(stocks), List.copyOf(candidates), List.copyOf(reasons), explanation, e,
                    null);
        }

        private BuyPlanCalculator.Candidate candidate(AdvisorTools.PricedStock stock, BigDecimal shares) {
            return new BuyPlanCalculator.Candidate(stock.symbol(), stock.currency(),
                    stock.fund() ? BuyPlanCalculator.Kind.FUND : BuyPlanCalculator.Kind.STOCK, false,
                    AdvisorCalculator.percent(stock.dividendPerShareLast12Months(), stock.price()),
                    stock.price().multiply(stock.rateToBase()),
                    stock.dividendPerShareLast12Months().multiply(stock.rateToBase()), shares);
        }

        /** Plan items that buy exactly {@code shares} of each (the amount is shares × price). */
        private List<AdvisorCalculator.PlanItem> items(List<AdvisorTools.PricedStock> stocks,
                                                       List<BuyPlanCalculator.Candidate> candidates,
                                                       List<BigDecimal> shares) {
            var items = new ArrayList<AdvisorCalculator.PlanItem>();
            for (int i = 0; i < stocks.size(); i++) {
                var stock = stocks.get(i);
                items.add(new AdvisorCalculator.PlanItem(stock.symbol(), shares.get(i).multiply(candidates.get(i).priceInBase()),
                        stock.price(), stock.rateToBase(), stock.dividendPerShareLast12Months(), BigDecimal.ZERO));
            }
            return items;
        }

        private static Map<String, BigDecimal> shares(List<BuyPlanCalculator.Candidate> candidates, List<BigDecimal> shares) {
            var result = new LinkedHashMap<String, BigDecimal>();
            for (int i = 0; i < candidates.size(); i++) {
                if (shares.get(i).signum() > 0) {
                    result.put(candidates.get(i).symbol().toUpperCase(Locale.ROOT), shares.get(i));
                }
            }
            return result;
        }

        Accepted check(ToolInputs.SubmitBuyPlan p, String evidence) {
            var buys = p.buys() == null ? List.<ToolInputs.PlannedBuy>of() : p.buys();
            if (buys.isEmpty()) {
                throw new ToolException("The plan has no stocks. Add at least one.");
            }
            if (buys.size() > ToolInputs.MAX_BUYS) {
                throw new ToolException("At most " + ToolInputs.MAX_BUYS + " stocks per plan.");
            }
            if (p.explanation() == null || p.explanation().isBlank()) {
                throw new ToolException("Add the explanation of the plan.");
            }
            String verdict = null;
            if (challenge) {
                verdict = p.verdict() == null ? "" : p.verdict().strip().toUpperCase(Locale.ROOT);
                if (!verdict.equals("AGREE") && !verdict.equals("DISAGREE")) {
                    throw new ToolException("Set verdict to \"agree\" (you hand in the user's version) or \"disagree\" "
                            + "(you hand in a different plan).");
                }
            }
            var seen = new HashSet<String>();
            var amounts = new ArrayList<BigDecimal>();
            BigDecimal total = BigDecimal.ZERO;
            for (var buy : buys) {
                String symbol = buy.symbol() == null ? "" : buy.symbol().strip().toUpperCase(Locale.ROOT);
                if (!seen.add(symbol)) {
                    throw new ToolException(symbol + " is in the plan twice. List it once with the whole amount.");
                }
                BigDecimal amount;
                try {
                    amount = new BigDecimal(buy.amount().strip());
                } catch (NumberFormatException | NullPointerException e) {
                    throw new ToolException("The amount of " + symbol + " must be a decimal number such as \"1500\".");
                }
                if (amount.signum() <= 0) {
                    throw new ToolException("The amount of " + symbol + " must be positive.");
                }
                amounts.add(amount);
                total = total.add(amount);
            }
            String c = " " + b.baseCurrency();
            if (total.compareTo(b.budget()) > 0) {
                throw new ToolException("The amounts add up to " + total.toPlainString() + c + ", above the budget of "
                        + b.budget().toPlainString() + c + " (cash " + b.cash().toPlainString() + " + loan room "
                        + b.loanRoom().toPlainString() + "). Lower them.");
            }

            var stocks = buys.stream().map(buy -> tools.priced(buy.symbol(), s.baseCurrency(), today)).toList();
            var candidates = new ArrayList<BuyPlanCalculator.Candidate>();
            var wanted = new LinkedHashMap<String, BigDecimal>();
            for (int i = 0; i < stocks.size(); i++) {
                var stock = stocks.get(i);
                BigDecimal priceInBase = stock.price().multiply(stock.rateToBase());
                BigDecimal shares = amounts.get(i).divide(priceInBase, 0, RoundingMode.DOWN);
                if (shares.signum() == 0) {
                    throw new ToolException(stock.symbol() + ": " + amounts.get(i).toPlainString() + c
                            + " is less than one share (" + priceInBase.setScale(4, RoundingMode.HALF_EVEN).toPlainString()
                            + c + "). Raise the amount or leave the stock out.");
                }
                candidates.add(candidate(stock, shares));
                wanted.put(stock.symbol().toUpperCase(Locale.ROOT), shares);
            }

            BigDecimal minimum = AdvisorCalculator.money(b.budget().multiply(MIN_SHARE_OF_BUDGET));
            if ("AGREE".equals(verdict) && !wanted.equals(users) && !wanted.equals(proposed)) {
                throw new ToolException("You agreed with the user's version, but these amounts buy different shares. "
                        + "Hand in exactly the amounts of the user's version, or set verdict to \"disagree\".");
            }
            if (!wanted.equals(proposed) && !wanted.equals(users) && total.compareTo(minimum) < 0) {
                throw new ToolException("The amounts add up to " + total.toPlainString() + c + ", but the user decided to "
                        + "invest the whole budget of " + b.budget().toPlainString() + c + (b.loanRoom().signum() > 0
                        ? " (cash " + b.cash().toPlainString() + " + loan " + b.loanRoom().toPlainString() + ")" : "")
                        + ": the amounts must add up to at least " + minimum.toPlainString() + c + ". Raise them. "
                        + "If you think borrowing is unwise, still spend the budget and say so in the explanation.");
            }

            var allocation = BuyPlanCalculator.allocate(now, account, candidates, limits);
            var e = BuyPlanCalculator.evaluate(now, account, candidates, allocation.shares(), limits);
            if (!allocation.adjustments().isEmpty()) {
                proposed = shares(candidates, allocation.shares());
                throw new ToolException("The app applied the limits to the whole plan:\n- "
                        + String.join("\n- ", allocation.adjustments())
                        + "\n\nHand the plan in again with exactly these amounts (leave out stocks with 0 shares), and "
                        + "make the reasons and explanation match these figures:\n" + figures(e, candidates));
            }
            if (!e.violations().isEmpty()) { // cannot happen after allocate; never show a plan that breaks a limit
                throw new ToolException("The plan breaks a limit: " + String.join(" ", e.violations()) + " Lower the amounts.");
            }
            String figures = figures(e, candidates);
            String text = p.explanation() + "\n" + String.join("\n",
                    buys.stream().map(x -> x.reason() == null ? "" : x.reason()).toList());
            var unsupported = unsupportedPercentages(text, evidence + "\n" + figures);
            if (!unsupported.isEmpty()) {
                throw new ToolException("These percentages in your text are not in any tool result or the app's figures: "
                        + String.join(", ", unsupported) + ". Rewrite the reasons and explanation with the figures below "
                        + "(or without figures), and hand in the same amounts:\n" + figures);
            }

            var plan = AdvisorCalculator.plan(items(stocks, candidates, allocation.shares()), b.cash(), s.holdingsValue(),
                    s.loan(), s.loanAnnualRatePercent());
            return new Accepted(plan, stocks, candidates, buys.stream().map(ToolInputs.PlannedBuy::reason).toList(),
                    p.explanation().strip(), e, verdict);
        }

        /** The plan's figures, as the app computed them, for the AI to use in its text. */
        String figures(BuyPlanCalculator.Evaluation e, List<BuyPlanCalculator.Candidate> candidates) {
            String c = " " + b.baseCurrency();
            var sb = new StringBuilder();
            for (int i = 0; i < candidates.size(); i++) {
                var line = e.lines().get(i);
                if (line.shares().signum() == 0) {
                    continue;
                }
                var cand = candidates.get(i);
                // Rounded up to the cent, so the same whole shares are bought when it is handed in again.
                BigDecimal amount = line.shares().multiply(cand.priceInBase()).setScale(2, RoundingMode.CEILING);
                sb.append("- ").append(line.symbol()).append(cand.kind() == BuyPlanCalculator.Kind.FUND ? " (ETF or fund)"
                                : line.highYield() ? " (high-yield stock)" : " (stock)")
                        .append(": ").append(line.shares().toPlainString()).append(" shares, amount \"")
                        .append(amount.toPlainString()).append('"').append(c)
                        .append("; weight of all portfolios ").append(pct(line.weightNowPercent())).append(" → ")
                        .append(pct(line.weightAfterPercent()))
                        .append(line.limitPercent() == null ? "" : " (limit " + pct(line.limitPercent()) + ")")
                        .append("; dividend yield ").append(pct(cand.yieldPercent())).append('\n');
            }
            sb.append("All portfolios: dividend yield ").append(pct(e.yieldNowPercent())).append(" → ")
                    .append(pct(e.yieldAfterPercent())).append("; high-yield holdings ").append(pct(e.highYieldNowPercent()))
                    .append(" → ").append(pct(e.highYieldAfterPercent()))
                    .append(limits.maxHighYieldPercent() == null ? "" : " (limit " + pct(limits.maxHighYieldPercent()) + ")");
            for (var cur : e.currencies()) {
                sb.append("; ").append(cur.currency()).append(' ').append(pct(cur.nowPercent())).append(" → ")
                        .append(pct(cur.afterPercent()))
                        .append(cur.limitPercent() == null ? "" : " (limit " + pct(cur.limitPercent()) + ")");
            }
            sb.append("\nLoan-to-value of \"").append(b.portfolioName()).append("\": ")
                    .append(pct(b.loanToValuePercent())).append(" → ").append(pct(e.loanToValueAfterPercent()))
                    .append(b.maxLoanToValuePercent() == null ? "" : " (maximum " + pct(b.maxLoanToValuePercent()) + ")");
            return sb.toString();
        }
    }

    private static String pct(BigDecimal v) {
        return v == null ? "unknown" : v.stripTrailingZeros().toPlainString() + " %";
    }

    private static final Pattern PERCENT = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s?%");
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");

    /**
     * The percentages in {@code text} that match no number in {@code evidence}, at the precision written:
     * "12 %" matches 11.6 to 12.4, "4.3 %" matches 4.25 to 4.35. A decimal comma is read as a point.
     */
    static List<String> unsupportedPercentages(String text, String evidence) {
        var known = new TreeSet<BigDecimal>();
        var numbers = NUMBER.matcher(evidence);
        while (numbers.find()) {
            known.add(new BigDecimal(numbers.group()));
        }
        var result = new ArrayList<String>();
        var m = PERCENT.matcher(text);
        while (m.find()) {
            BigDecimal x = new BigDecimal(m.group(1).replace(',', '.'));
            BigDecimal tolerance = BigDecimal.ONE.movePointLeft(Math.max(x.scale(), 0)).divide(BigDecimal.TWO);
            BigDecimal nearest = known.ceiling(x.subtract(tolerance));
            if (nearest == null || nearest.compareTo(x.add(tolerance)) > 0) {
                result.add(m.group(1) + " %");
            }
        }
        return result.stream().distinct().toList();
    }

    // ---- the response -------------------------------------------------------------------------------------

    private BuyPlanResponse respond(Accepted a, Setup x, String model, String verdict, List<String> warnings) {
        BuyPlanBudget b = x.budget();
        var report = x.report();
        String mainCurrency = x.now().mainCurrency();
        PortfolioLimits limits = x.limits();
        var plan = a.plan();
        var e = a.evaluation();
        var buys = new ArrayList<BuyPlanResponse.Buy>();
        var notes = new ArrayList<String>();
        for (int i = 0; i < a.stocks().size(); i++) {
            var stock = a.stocks().get(i);
            var bought = plan.purchases().get(i);
            var line = e.lines().get(i);
            buys.add(new BuyPlanResponse.Buy(stock.symbol(), stock.name(), stock.fund(), line.highYield(), bought.shares(),
                    stock.price(), stock.currency(), bought.priceInBase(), bought.cost(), bought.dividendYieldPercent(),
                    bought.expectedMonthlyDividends(), line.weightNowPercent(), line.weightAfterPercent(),
                    line.limitPercent(), a.reasons().get(i)));
            if (stock.note() != null) {
                notes.add(stock.note());
            }
        }
        notes.add("Weights are of all portfolios together, in " + mainCurrency + ". Whole shares at live prices; broker "
                + "fees and taxes are not included. Dividends are gross and assume the last 12 months' dividends repeat.");
        var all = new BuyPlanResponse.AllPortfolios(mainCurrency, e.yieldNowPercent(), e.yieldAfterPercent(),
                e.highYieldNowPercent(), e.highYieldAfterPercent(), limits.maxHighYieldPercent(), e.currencies(), limits);
        return new BuyPlanResponse(b, List.copyOf(buys), plan.totalCost(), plan.cashUsed(), plan.loanUsed(),
                plan.cashLeft(), plan.loanAfter(), plan.loanToValueAfterPercent(), plan.extraAnnualInterest(),
                plan.addedAnnualDividends(), plan.addedMonthlyDividends(), all,
                goals(b, plan.addedMonthlyDividends(), report, notes), a.explanation(), model, verdict,
                List.copyOf(warnings), List.copyOf(notes));
    }

    /** Income goals that apply to the portfolio: those of all portfolios first (combined income), then its own. */
    private List<BuyPlanResponse.GoalImpact> goals(BuyPlanBudget b, BigDecimal addedMonthly,
                                                   AdvisorTools.AllPortfoliosReport report, List<String> notes) {
        var before = new ArrayList<>(report.sharedIncomeGoals());
        report.portfolios().stream()
                .filter(r -> r.portfolio().portfolioId() == b.portfolioId())
                .findFirst()
                .ifPresent(r -> before.addAll(r.incomeGoals()));
        var result = new ArrayList<BuyPlanResponse.GoalImpact>();
        for (var g : before) {
            BigDecimal incomeAfter = null;
            BigDecimal progressAfter = null;
            if (g.estimatedMonthlyIncome() != null) {
                try {
                    var after = AdvisorCalculator.incomeProgressAfter(g.estimatedMonthlyIncome(), addedMonthly,
                            marketData.exchangeRate(b.baseCurrency(), g.currency()), g.targetMonthlyIncome());
                    incomeAfter = after.estimatedMonthlyIncome();
                    progressAfter = after.progressPercent();
                } catch (UnknownSymbolException | MarketDataUnavailableException e) {
                    notes.add("No exchange rate from " + b.baseCurrency() + " to " + g.currency() + ": the progress of \""
                            + g.objective() + "\" after the plan is unknown.");
                }
            }
            result.add(new BuyPlanResponse.GoalImpact(g.objective(), g.appliesTo(), g.targetMonthlyIncome(),
                    g.currency(), g.estimatedMonthlyIncome(), g.progressPercent(), incomeAfter, progressAfter));
        }
        return List.copyOf(result);
    }

    private BigDecimal maxLoanToValue() {
        return profiles.findByUserId(currentUser.id()).map(InvestorProfile::getMaxLoanToValue).orElse(null);
    }
}
