package com.morediv.advisor;

import com.morediv.auth.CurrentUser;
import com.morediv.marketdata.MarketDataProvider;
import com.morediv.marketdata.MarketDataUnavailableException;
import com.morediv.marketdata.UnknownSymbolException;
import com.morediv.portfolio.PortfolioSnapshot;
import com.morediv.portfolio.PortfolioSnapshots;
import com.morediv.shared.ApiErrors;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The monthly buy plan: Java computes the budget (new cash plus the loan room at a target loan-to-value),
 * the AI picks the stocks and explains why, and Java checks the plan and computes every figure shown: shares,
 * costs, the loan used, the loan-to-value after, dividends and goal progress. A plan above the budget or with
 * an amount below one share goes back to the AI to fix. Nothing is saved (prototype).
 *
 * <p>Not @Transactional: the AI call takes up to a few minutes and must not hold a DB connection.
 */
@Service
class BuyPlanService {

    private static final Logger log = LoggerFactory.getLogger(BuyPlanService.class);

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

    BuyPlanService(PortfolioSnapshots portfolios, AdvisorService advisorService, AdvisorTools tools,
                   MarketDataProvider marketData, InvestmentAdvisor advisor, InvestorProfileRepository profiles,
                   CurrentUser currentUser) {
        this.portfolios = portfolios;
        this.advisorService = advisorService;
        this.tools = tools;
        this.marketData = marketData;
        this.advisor = advisor;
        this.profiles = profiles;
        this.currentUser = currentUser;
    }

    /** The budget alone, without the AI: cheap, for the form. */
    BuyPlanBudget budget(BuyPlanRequest r) {
        return budget(r, portfolios.snapshot(r.portfolioId()), maxLoanToValue());
    }

    BuyPlanResponse plan(BuyPlanRequest r) {
        BigDecimal maxLtv = maxLoanToValue();
        PortfolioSnapshot s = portfolios.snapshot(r.portfolioId()); // also checks ownership
        if (s.loan() == null) {
            throw new AdvisorException(HttpStatus.SERVICE_UNAVAILABLE, "The margin loan of \"" + s.name()
                    + "\" could not be converted to " + s.baseCurrency() + " right now. Try again later.", null);
        }
        if (!advisor.available()) {
            throw new AdvisorException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The assistant is not set up: put ANTHROPIC_API_KEY in backend/.env and restart the backend.", null);
        }
        BuyPlanBudget budget = budget(r, s, maxLtv);
        var conversation = advisorService.overallConversation(List.of(), brief(budget));
        LocalDate today = conversation.today();
        Accepted accepted = advisor.planBuys(conversation, submitted -> check(submitted, budget, s, today));
        return respond(accepted, budget, conversation, maxLtv);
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

    // ---- checking the AI's plan ---------------------------------------------------------------------------

    private record Accepted(AdvisorCalculator.Plan plan, List<AdvisorTools.PricedStock> stocks, List<String> reasons,
                            String explanation) {
    }

    private Accepted check(ToolInputs.SubmitBuyPlan p, BuyPlanBudget b, PortfolioSnapshot s, LocalDate today) {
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
        BigDecimal minimum = AdvisorCalculator.money(b.budget().multiply(MIN_SHARE_OF_BUDGET));
        if (total.compareTo(minimum) < 0) {
            throw new ToolException("The amounts add up to " + total.toPlainString() + c + ", but the user decided to "
                    + "invest the whole budget of " + b.budget().toPlainString() + c + (b.loanRoom().signum() > 0
                    ? " (cash " + b.cash().toPlainString() + " + loan " + b.loanRoom().toPlainString() + ")" : "")
                    + ": the amounts must add up to at least " + minimum.toPlainString() + c + ". Raise them. "
                    + "If you think borrowing is unwise, still spend the budget and say so in the explanation.");
        }
        var stocks = buys.stream().map(buy -> tools.priced(buy.symbol(), s.baseCurrency(), today)).toList();
        var items = new ArrayList<AdvisorCalculator.PlanItem>();
        for (int i = 0; i < stocks.size(); i++) {
            var stock = stocks.get(i);
            BigDecimal held = s.positions().stream()
                    .filter(pos -> pos.symbol().equalsIgnoreCase(stock.symbol()) && pos.marketValueInBase() != null)
                    .map(PortfolioSnapshot.Position::marketValueInBase)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            items.add(new AdvisorCalculator.PlanItem(stock.symbol(), amounts.get(i), stock.price(), stock.rateToBase(),
                    stock.dividendPerShareLast12Months(), held));
        }
        var plan = AdvisorCalculator.plan(items, b.cash(), s.holdingsValue(), s.loan(), s.loanAnnualRatePercent());
        for (int i = 0; i < stocks.size(); i++) {
            var bought = plan.purchases().get(i);
            if (bought.shares().signum() == 0) {
                throw new ToolException(stocks.get(i).symbol() + ": " + amounts.get(i).toPlainString() + c
                        + " is less than one share (" + bought.priceInBase().toPlainString() + c
                        + "). Raise the amount or leave the stock out.");
            }
        }
        if (plan.loanUsed().compareTo(b.loanRoom()) > 0) { // cannot happen when the amounts fit the budget
            throw new ToolException("The plan borrows more than the loan room. Lower the amounts.");
        }
        return new Accepted(plan, stocks, buys.stream().map(ToolInputs.PlannedBuy::reason).toList(),
                p.explanation().strip());
    }

    // ---- the response -------------------------------------------------------------------------------------

    private BuyPlanResponse respond(Accepted a, BuyPlanBudget b, InvestmentAdvisor.Conversation conversation,
                                    BigDecimal maxLtv) {
        var plan = a.plan();
        var buys = new ArrayList<BuyPlanResponse.Buy>();
        var notes = new ArrayList<String>();
        for (int i = 0; i < a.stocks().size(); i++) {
            var stock = a.stocks().get(i);
            var bought = plan.purchases().get(i);
            buys.add(new BuyPlanResponse.Buy(stock.symbol(), stock.name(), bought.shares(), stock.price(),
                    stock.currency(), bought.priceInBase(), bought.cost(), bought.dividendYieldPercent(),
                    bought.expectedMonthlyDividends(), bought.weightAfterPercent(), a.reasons().get(i)));
            if (stock.note() != null) {
                notes.add(stock.note());
            }
        }
        notes.add("Whole shares at live prices; broker fees and taxes are not included. Dividends are gross and "
                + "assume the last 12 months' dividends repeat.");
        return new BuyPlanResponse(b, List.copyOf(buys), plan.totalCost(), plan.cashUsed(), plan.loanUsed(),
                plan.cashLeft(), plan.loanAfter(), plan.loanToValueAfterPercent(), plan.extraAnnualInterest(),
                plan.addedAnnualDividends(), plan.addedMonthlyDividends(),
                goals(b, plan.addedMonthlyDividends(), conversation, maxLtv, notes), a.explanation(), List.copyOf(notes));
    }

    /** Income goals that apply to the portfolio: those of all portfolios first (combined income), then its own. */
    private List<BuyPlanResponse.GoalImpact> goals(BuyPlanBudget b, BigDecimal addedMonthly,
                                                   InvestmentAdvisor.Conversation c, BigDecimal maxLtv,
                                                   List<String> notes) {
        AdvisorTools.AllPortfoliosReport report;
        try {
            report = tools.allPortfolios(c.portfolios(), c.sharedGoals(), maxLtv, c.today());
        } catch (RuntimeException e) {
            log.warn("Goal progress for the buy plan failed", e);
            notes.add("Goal progress could not be computed right now.");
            return List.of();
        }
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
