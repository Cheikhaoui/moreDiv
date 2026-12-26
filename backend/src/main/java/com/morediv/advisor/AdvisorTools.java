package com.morediv.advisor;

import com.morediv.advisor.AdvisorCalculator.PerShare;
import com.morediv.advisor.AdvisorCalculator.YearTotal;
import com.morediv.marketdata.DividendEvent;
import com.morediv.marketdata.InstrumentMatch;
import com.morediv.marketdata.MarketDataProvider;
import com.morediv.marketdata.MarketDataUnavailableException;
import com.morediv.marketdata.Quote;
import com.morediv.marketdata.UnknownSymbolException;
import com.morediv.portfolio.PortfolioSnapshot;
import com.morediv.portfolio.PortfolioSnapshots;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import org.springframework.stereotype.Component;

/**
 * The read-only tools behind Claude's answers. Every figure is computed here or in the portfolio feature,
 * never by the model. Results are plain records; the caller serializes them to JSON.
 */
@Component
class AdvisorTools {

    static final int SEARCH_LIMIT = 8;
    static final int DIVIDEND_YEARS = 5;

    private final PortfolioSnapshots portfolios;
    private final MarketDataProvider marketData;

    AdvisorTools(PortfolioSnapshots portfolios, MarketDataProvider marketData) {
        this.portfolios = portfolios;
        this.marketData = marketData;
    }

    // ---- get_portfolio ------------------------------------------------------------------------------------

    /**
     * @param dividendIncome                  per holding, from the last 12 months' dividends per share
     * @param estimatedAnnualDividendIncome   sum of dividendIncome, base currency, gross (before withholding tax)
     * @param dividendYieldOnValuePercent     estimatedAnnualDividendIncome / holdingsValue
     * @param incomeGoals                     each goal with a target monthly income that applies to this portfolio
     * @param maxLoanToValuePercent           the user's maximum loan-to-value (investor profile)
     */
    record PortfolioReport(PortfolioSnapshot portfolio, List<PositionIncome> dividendIncome,
                           BigDecimal estimatedAnnualDividendIncome, BigDecimal estimatedMonthlyDividendIncome,
                           BigDecimal dividendYieldOnValuePercent, List<IncomeGoalProgress> incomeGoals,
                           BigDecimal maxLoanToValuePercent, Boolean loanToValueAboveMax, List<String> notes) {
    }

    /**
     * @param appliesTo              "all portfolios" or "this portfolio"
     * @param estimatedMonthlyIncome the income counted for the goal, converted to the goal's currency
     * @param progressPercent        estimatedMonthlyIncome / targetMonthlyIncome
     */
    record IncomeGoalProgress(String objective, String appliesTo, BigDecimal targetMonthlyIncome, String currency,
                              BigDecimal estimatedMonthlyIncome, BigDecimal progressPercent) {
    }

    /** Money per share in the holding's currency; income in the base currency. */
    record PositionIncome(String symbol, String currency, BigDecimal dividendPerShareLast12Months,
                          BigDecimal yieldOnPricePercent, BigDecimal yieldOnCostPercent,
                          BigDecimal estimatedAnnualIncomeInBase) {
    }

    /**
     * @param goals the goals that apply to this portfolio (shared ones included)
     */
    PortfolioReport portfolio(long portfolioId, List<GoalResponse> goals, BigDecimal maxLtv, LocalDate today) {
        PortfolioSnapshot s = portfolios.snapshot(portfolioId);
        var notes = new ArrayList<String>();

        List<CompletableFuture<PositionIncome>> futures;
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            futures = s.positions().stream()
                    .map(p -> CompletableFuture.supplyAsync(() -> income(p, today, notes), executor))
                    .toList();
        }
        List<PositionIncome> incomes = futures.stream().map(CompletableFuture::join).toList();

        BigDecimal annual = incomes.stream()
                .map(PositionIncome::estimatedAnnualIncomeInBase)
                .filter(v -> v != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        annual = AdvisorCalculator.money(annual);
        BigDecimal monthly = AdvisorCalculator.monthly(annual);
        var incomeGoals = incomeGoals(goals, monthly, s.baseCurrency(), notes);
        if (incomeGoals.stream().anyMatch(g -> g.appliesTo().equals(ALL_PORTFOLIOS))) {
            notes.add("For goals of all portfolios, progress here counts only this portfolio's income; "
                    + "the combined progress is in the assistant on the portfolios page.");
        }
        Boolean aboveMax = maxLtv == null || s.loanToValuePercent() == null
                ? null : s.loanToValuePercent().compareTo(maxLtv) > 0;
        if (s.holdingsNotValued() > 0) {
            notes.add(s.holdingsNotValued() + " holding(s) have no live price and are left out of the totals.");
        }
        notes.add("Dividend income is gross (before withholding tax) and assumes the last 12 months' dividends repeat.");

        return new PortfolioReport(s, incomes, annual, monthly, AdvisorCalculator.percent(annual, s.holdingsValue()),
                incomeGoals, maxLtv, aboveMax, List.copyOf(notes));
    }

    private PositionIncome income(PortfolioSnapshot.Position p, LocalDate today, List<String> notes) {
        BigDecimal perShare;
        try {
            perShare = AdvisorCalculator.trailingTwelveMonths(dividendsIn(p.symbol(), p.currency(), today.minusYears(1)), today);
        } catch (UnknownSymbolException | MarketDataUnavailableException e) {
            synchronized (notes) {
                notes.add("Dividends of " + p.symbol() + " could not be loaded.");
            }
            return new PositionIncome(p.symbol(), p.currency(), null, null, null, null);
        }
        BigDecimal income = p.rateToBase() == null ? null : AdvisorCalculator.annualIncome(p.shares(), perShare, p.rateToBase());
        return new PositionIncome(p.symbol(), p.currency(), perShare, AdvisorCalculator.percent(perShare, p.price()),
                AdvisorCalculator.percent(perShare, p.averageCost()), income);
    }

    // ---- get_all_portfolios (overall chat) -----------------------------------------------------------------

    /**
     * @param combinedCurrency the base currency most portfolios use (ties: the first portfolio by name)
     * @param stockExposure    each stock's share of all portfolios together, the same stock summed across portfolios
     * @param currencyExposure each currency's share of all holdings together
     */
    record AllPortfoliosReport(List<PortfolioReport> portfolios, String combinedCurrency,
                               AdvisorCalculator.Combined combined, List<IncomeGoalProgress> sharedIncomeGoals,
                               List<AdvisorCalculator.Exposure> stockExposure,
                               List<AdvisorCalculator.Exposure> currencyExposure, List<String> notes) {
    }

    /**
     * @param contexts    each portfolio with its own goals; shared goals are measured on the combined income
     * @param sharedGoals the goals for all portfolios together
     */
    AllPortfoliosReport allPortfolios(List<InvestmentAdvisor.PortfolioContext> contexts, List<GoalResponse> sharedGoals,
                                      BigDecimal maxLtv, LocalDate today) {
        if (contexts.isEmpty()) {
            throw new ToolException("The user has no portfolios yet.");
        }
        var reports = contexts.stream().map(c -> portfolio(c.portfolioId(), c.goals(), maxLtv, today)).toList();
        String currency = mostCommonBaseCurrency(contexts);
        var notes = new ArrayList<String>();
        var totals = new ArrayList<AdvisorCalculator.PortfolioTotals>();
        var stocks = new ArrayList<java.util.Map.Entry<String, BigDecimal>>();
        var currencies = new ArrayList<java.util.Map.Entry<String, BigDecimal>>();
        for (var r : reports) {
            var s = r.portfolio();
            BigDecimal rate;
            try {
                rate = marketData.exchangeRate(s.baseCurrency(), currency);
            } catch (UnknownSymbolException | MarketDataUnavailableException e) {
                notes.add("Portfolio \"" + s.name() + "\" is left out of the combined totals: no exchange rate from "
                        + s.baseCurrency() + " to " + currency + ".");
                continue;
            }
            totals.add(new AdvisorCalculator.PortfolioTotals(s.holdingsValue(), s.loan(),
                    r.estimatedAnnualDividendIncome(), rate));
            for (var p : s.positions()) {
                if (p.marketValueInBase() != null) {
                    BigDecimal v = p.marketValueInBase().multiply(rate);
                    stocks.add(java.util.Map.entry(p.symbol(), v));
                    currencies.add(java.util.Map.entry(p.currency(), v));
                }
            }
        }
        notes.add("Combined amounts are in " + currency + ". Dividend income is gross, from the last 12 months' dividends.");
        var combined = AdvisorCalculator.combine(currency, totals);
        return new AllPortfoliosReport(reports, currency, combined,
                incomeGoals(sharedGoals, combined.estimatedMonthlyDividendIncome(), currency, notes),
                AdvisorCalculator.exposure(stocks), AdvisorCalculator.exposure(currencies), List.copyOf(notes));
    }

    private static String mostCommonBaseCurrency(List<InvestmentAdvisor.PortfolioContext> contexts) {
        var counts = new java.util.LinkedHashMap<String, Integer>(); // keeps the first-seen order for ties
        contexts.forEach(c -> counts.merge(c.baseCurrency(), 1, Integer::sum));
        String best = null;
        for (var e : counts.entrySet()) {
            if (best == null || e.getValue() > counts.get(best)) {
                best = e.getKey();
            }
        }
        return best;
    }

    // ---- get_stock_info -----------------------------------------------------------------------------------

    record StockInfo(String symbol, String name, String exchange, BigDecimal price, String currency, Instant priceTime,
                     BigDecimal dividendPerShareLast12Months, BigDecimal dividendYieldPercent,
                     List<YearTotal> dividendsPerShareByYear, String note) {
    }

    StockInfo stockInfo(String symbol, LocalDate today) {
        String sym = symbol(symbol);
        Quote q = quote(sym);
        var price = Price.of(q.price(), q.currency());
        List<PerShare> dividends;
        try {
            dividends = dividendsIn(sym, price.currency(), LocalDate.of(today.getYear() - DIVIDEND_YEARS, 1, 1));
        } catch (UnknownSymbolException | MarketDataUnavailableException e) {
            return new StockInfo(q.symbol(), q.name(), q.exchangeName(), price.amount(), price.currency(), q.marketTime(),
                    null, null, List.of(), "Dividend history could not be loaded right now.");
        }
        BigDecimal ttm = AdvisorCalculator.trailingTwelveMonths(dividends, today);
        return new StockInfo(q.symbol(), q.name(), q.exchangeName(), price.amount(), price.currency(), q.marketTime(),
                ttm, AdvisorCalculator.percent(ttm, price.amount()), AdvisorCalculator.byYear(dividends, today),
                dividends.isEmpty() ? "No dividends in the last " + DIVIDEND_YEARS + " years." : null);
    }

    // ---- search_stocks ------------------------------------------------------------------------------------

    List<InstrumentMatch> search(String query) {
        if (query == null || query.isBlank()) {
            throw new ToolException("Give a company name, ticker or ISIN to search for.");
        }
        try {
            return marketData.search(query.strip()).stream().limit(SEARCH_LIMIT).toList();
        } catch (MarketDataUnavailableException e) {
            throw new ToolException("Stock search is not available right now.");
        }
    }

    // ---- simulate_purchase --------------------------------------------------------------------------------

    record PurchaseReport(String symbol, String name, String baseCurrency, BigDecimal amount, BigDecimal price,
                          String priceCurrency, BigDecimal rateToBase, boolean fundedWithLoan,
                          AdvisorCalculator.Purchase result, BigDecimal maxLoanToValuePercent,
                          Boolean exceedsMaxLoanToValue, List<String> notes) {
    }

    PurchaseReport simulatePurchase(long portfolioId, BigDecimal maxLtv, String symbol, String amountText,
                                    boolean fundedWithLoan, LocalDate today) {
        BigDecimal amount;
        try {
            amount = new BigDecimal(amountText.strip());
        } catch (NumberFormatException | NullPointerException e) {
            throw new ToolException("amount must be a decimal number such as \"500\".");
        }
        if (amount.signum() <= 0) {
            throw new ToolException("amount must be positive.");
        }
        String sym = symbol(symbol);
        PortfolioSnapshot s = portfolios.snapshot(portfolioId);
        if (s.loan() == null) {
            throw new ToolException("The margin loan could not be converted to " + s.baseCurrency() + " right now.");
        }
        PricedStock stock = priced(sym, s.baseCurrency(), today);
        var notes = new ArrayList<String>();
        if (stock.note() != null) {
            notes.add(stock.note());
        }
        BigDecimal currentValue = s.positions().stream()
                .filter(p -> p.symbol().equalsIgnoreCase(sym) && p.marketValueInBase() != null)
                .map(PortfolioSnapshot.Position::marketValueInBase)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (fundedWithLoan && !s.marginEnabled()) {
            notes.add("Margin is not enabled for this portfolio.");
        }
        if (fundedWithLoan && s.loanAnnualRatePercent() == null) {
            notes.add("No loan interest rate is recorded, so the interest cost is unknown.");
        }
        notes.add("Whole shares only; broker fees and taxes are not included.");

        var result = AdvisorCalculator.purchase(amount, stock.price(), stock.rateToBase(),
                stock.dividendPerShareLast12Months(), s.holdingsValue(), currentValue, s.loan(), fundedWithLoan,
                s.loanAnnualRatePercent());
        Boolean exceeds = maxLtv == null || result.loanToValueAfterPercent() == null
                ? null : result.loanToValueAfterPercent().compareTo(maxLtv) > 0;
        return new PurchaseReport(stock.symbol(), stock.name(), s.baseCurrency(), amount, stock.price(),
                stock.currency(), stock.rateToBase(), fundedWithLoan, result, maxLtv, exceeds, List.copyOf(notes));
    }

    /**
     * A stock's price and last 12 months' dividends, with the exchange rate to a portfolio's base currency.
     *
     * @param price      one share in {@code currency} (London prices in pounds, not pence)
     * @param rateToBase 1 unit of {@code currency} in the base currency
     * @param fund       an ETF or other fund, by the provider's type
     * @param note       set when the dividends could not be loaded; they are 0 then
     */
    record PricedStock(String symbol, String name, BigDecimal price, String currency, BigDecimal rateToBase,
                       BigDecimal dividendPerShareLast12Months, boolean fund, String note) {
    }

    /** Whether the provider lists the symbol as an ETF or fund; false when it can't be asked. */
    boolean fund(String symbol) {
        try {
            return marketData.quote(symbol).fund();
        } catch (UnknownSymbolException | MarketDataUnavailableException e) {
            return false;
        }
    }

    PricedStock priced(String symbol, String baseCurrency, LocalDate today) {
        String sym = symbol(symbol);
        Quote q = quote(sym);
        var price = Price.of(q.price(), q.currency());
        BigDecimal rate;
        try {
            rate = marketData.exchangeRate(price.currency(), baseCurrency);
        } catch (UnknownSymbolException | MarketDataUnavailableException e) {
            throw new ToolException("No exchange rate from " + price.currency() + " to " + baseCurrency + " right now.");
        }
        try {
            BigDecimal perShare = AdvisorCalculator.trailingTwelveMonths(
                    dividendsIn(sym, price.currency(), today.minusYears(1)), today);
            return new PricedStock(q.symbol(), q.name(), price.amount(), price.currency(), rate, perShare, q.fund(), null);
        } catch (UnknownSymbolException | MarketDataUnavailableException e) {
            return new PricedStock(q.symbol(), q.name(), price.amount(), price.currency(), rate, BigDecimal.ZERO, q.fund(),
                    "Dividends of " + sym + " could not be loaded; expected dividends are shown as 0.");
        }
    }

    // ---- helpers ------------------------------------------------------------------------------------------

    static final String ALL_PORTFOLIOS = "all portfolios";

    /** Progress of each goal with a target income; monthlyIncome is in {@code currency}. */
    private List<IncomeGoalProgress> incomeGoals(List<GoalResponse> goals, BigDecimal monthlyIncome, String currency,
                                                 List<String> notes) {
        var result = new ArrayList<IncomeGoalProgress>();
        for (var g : goals) {
            if (g.targetMonthlyIncome() == null) {
                continue;
            }
            String appliesTo = g.shared() ? ALL_PORTFOLIOS : "this portfolio";
            BigDecimal rate;
            try {
                rate = marketData.exchangeRate(currency, g.currency());
            } catch (UnknownSymbolException | MarketDataUnavailableException e) {
                notes.add("No exchange rate from " + currency + " to " + g.currency() + ": progress of \""
                        + g.objective() + "\" is unknown.");
                result.add(new IncomeGoalProgress(g.objective(), appliesTo, g.targetMonthlyIncome(), g.currency(), null, null));
                continue;
            }
            var p = AdvisorCalculator.incomeProgress(monthlyIncome, rate, g.targetMonthlyIncome());
            result.add(new IncomeGoalProgress(g.objective(), appliesTo, g.targetMonthlyIncome(), g.currency(),
                    p.estimatedMonthlyIncome(), p.progressPercent()));
        }
        return List.copyOf(result);
    }

    /** London quotes and dividends are in pence ("GBp"); everything the tools return is in pounds. */
    record Price(BigDecimal amount, String currency) {
        static Price of(BigDecimal amount, String currency) {
            return "GBp".equals(currency) ? new Price(amount.movePointLeft(2), "GBP") : new Price(amount, currency);
        }
    }

    private Quote quote(String symbol) {
        try {
            return marketData.quote(symbol);
        } catch (UnknownSymbolException e) {
            throw new ToolException("Unknown symbol " + symbol + ". Use search_stocks to find the right one.");
        } catch (MarketDataUnavailableException e) {
            throw new ToolException("Market data for " + symbol + " is not available right now.");
        }
    }

    /** Dividends converted like prices; payments in another currency than {@code currency} are left out. */
    private List<PerShare> dividendsIn(String symbol, String currency, LocalDate from) {
        var result = new ArrayList<PerShare>();
        for (DividendEvent e : marketData.dividends(symbol, from)) {
            var p = Price.of(e.amount(), e.currency() == null ? currency : e.currency());
            if (p.currency().equalsIgnoreCase(currency)) {
                result.add(new PerShare(e.exDate(), p.amount()));
            }
        }
        return result;
    }

    private static String symbol(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            throw new ToolException("symbol is required.");
        }
        return symbol.strip().toUpperCase(Locale.ROOT);
    }
}
