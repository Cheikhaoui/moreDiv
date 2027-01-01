package com.morediv.advisor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Checks a buy plan against the investor's limits on all portfolios together, and cuts it to fit. Pure and
 * unit-tested; the AI only proposes stocks and amounts.
 *
 * <p>Every weight is a share of all portfolios together, after the whole plan:
 * {@code (value held in all portfolios + bought now) / (value of all portfolios + everything bought now)}.
 * Values are in the combined currency, except those named "InBase" (the base currency of the portfolio bought in).
 */
final class BuyPlanCalculator {

    private BuyPlanCalculator() {
    }

    enum Kind { STOCK, FUND }

    /**
     * One holding of one portfolio, in the combined currency.
     *
     * @param reit           marked as a REIT by the user (always high-yield)
     * @param yieldPercent   dividends of the last 12 months / price; null if unknown
     * @param annualDividends estimated, gross; null if unknown
     */
    record Position(String symbol, String currency, Kind kind, boolean reit, BigDecimal yieldPercent,
                    BigDecimal value, BigDecimal annualDividends) {
    }

    /** A symbol held in one or more portfolios, added up. */
    record Held(String symbol, String currency, Kind kind, boolean highYield, BigDecimal value) {
    }

    /** What all portfolios hold today. */
    record Current(String mainCurrency, BigDecimal value, BigDecimal annualDividends, Map<String, Held> held) {

        Held held(String symbol) {
            return held.get(symbol.toUpperCase(Locale.ROOT));
        }
    }

    /** Adds up the same symbol held in several portfolios and classifies each one with the limits. */
    static Current current(String mainCurrency, List<Position> positions, PortfolioLimits limits) {
        record Sum(String currency, Kind kind, boolean reit, BigDecimal yield, BigDecimal value) {
        }
        var sums = new LinkedHashMap<String, Sum>();
        BigDecimal value = BigDecimal.ZERO;
        BigDecimal dividends = BigDecimal.ZERO;
        for (var p : positions) {
            value = value.add(p.value());
            if (p.annualDividends() != null) {
                dividends = dividends.add(p.annualDividends());
            }
            sums.merge(p.symbol().toUpperCase(Locale.ROOT),
                    new Sum(p.currency(), p.kind(), p.reit(), p.yieldPercent(), p.value()),
                    (a, b) -> new Sum(a.currency(), a.kind() == Kind.FUND || b.kind() == Kind.FUND ? Kind.FUND : Kind.STOCK,
                            a.reit() || b.reit(), max(a.yield(), b.yield()), a.value().add(b.value())));
        }
        var held = new LinkedHashMap<String, Held>();
        sums.forEach((symbol, s) -> held.put(symbol,
                new Held(symbol, s.currency(), s.kind(), highYield(s.reit(), s.yield(), limits), s.value())));
        return new Current(mainCurrency, value, dividends, Map.copyOf(held));
    }

    /** A REIT, or a yield at or above the profile's high-yield threshold. */
    static boolean highYield(boolean reit, BigDecimal yieldPercent, PortfolioLimits limits) {
        BigDecimal from = limits.highYieldFromPercent();
        return reit || from != null && yieldPercent != null && yieldPercent.compareTo(from) >= 0;
    }

    /**
     * The portfolio bought in, in its base currency.
     *
     * @param budget        cash + the loan room; the plan never costs more
     * @param rateToCombined 1 unit of its base currency in the combined currency
     */
    record Account(BigDecimal holdingsValueInBase, BigDecimal loanInBase, BigDecimal cashInBase, BigDecimal budgetInBase,
                   BigDecimal maxLoanToValuePercent, BigDecimal rateToCombined) {
    }

    /**
     * A stock the AI proposed.
     *
     * @param priceInBase                 one share, in the base currency of the portfolio bought in
     * @param annualDividendPerShareInBase last 12 months' dividends per share, base currency
     * @param wantedShares                the shares the AI's amount buys
     */
    record Candidate(String symbol, String currency, Kind kind, boolean reit, BigDecimal yieldPercent,
                     BigDecimal priceInBase, BigDecimal annualDividendPerShareInBase, BigDecimal wantedShares) {
    }

    /** Never bought at all: a single stock yielding more than the profile allows. */
    static boolean excluded(Candidate c, PortfolioLimits l) {
        return c.kind() == Kind.STOCK && l.maxStockYieldPercent() != null && c.yieldPercent() != null
                && c.yieldPercent().compareTo(l.maxStockYieldPercent()) > 0;
    }

    /** The weight limit for one symbol: per stock, per high-yield stock or per fund; null = none. */
    static BigDecimal cap(Kind kind, boolean highYield, PortfolioLimits l) {
        if (kind == Kind.FUND) {
            return l.maxFundPercent();
        }
        return highYield ? min(l.maxStockPercent(), l.maxHighYieldStockPercent()) : l.maxStockPercent();
    }

    // ---- evaluating a plan --------------------------------------------------------------------------------

    /**
     * One stock of the plan, weights of all portfolios together.
     *
     * @param limitPercent its weight limit; null = none
     */
    record Line(String symbol, BigDecimal shares, BigDecimal costInBase, boolean highYield, BigDecimal weightNowPercent,
                BigDecimal weightAfterPercent, BigDecimal limitPercent) {
    }

    /** A currency's share of all portfolios, before and after the plan; limitPercent null for the main currency. */
    record CurrencyShare(String currency, BigDecimal nowPercent, BigDecimal afterPercent, BigDecimal limitPercent) {
    }

    /**
     * The whole plan together.
     *
     * @param violations the limits the plan breaks; empty for a plan that may be shown
     */
    record Evaluation(List<Line> lines, BigDecimal totalInBase, BigDecimal loanUsedInBase,
                      BigDecimal loanToValueAfterPercent, BigDecimal highYieldNowPercent,
                      BigDecimal highYieldAfterPercent, List<CurrencyShare> currencies, BigDecimal yieldNowPercent,
                      BigDecimal yieldAfterPercent, List<String> violations) {
    }

    static Evaluation evaluate(Current now, Account a, List<Candidate> candidates, List<BigDecimal> shares,
                               PortfolioLimits l) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal added = BigDecimal.ZERO;          // combined currency
        BigDecimal addedDividends = BigDecimal.ZERO; // combined currency
        var costs = new ArrayList<BigDecimal>();
        for (int i = 0; i < candidates.size(); i++) {
            var c = candidates.get(i);
            BigDecimal cost = AdvisorCalculator.money(shares.get(i).multiply(c.priceInBase()));
            costs.add(cost);
            total = total.add(cost);
            added = added.add(cost.multiply(a.rateToCombined()));
            addedDividends = addedDividends.add(shares.get(i).multiply(c.annualDividendPerShareInBase()).multiply(a.rateToCombined()));
        }
        BigDecimal after = now.value().add(added);
        var violations = new ArrayList<String>();
        if (total.compareTo(a.budgetInBase()) > 0) {
            violations.add("The plan costs more than the budget.");
        }

        // Each stock: its weight against its own limit.
        var lines = new ArrayList<Line>();
        BigDecimal highYieldBought = BigDecimal.ZERO;
        boolean buysHighYield = false;
        var bought = new TreeMap<String, BigDecimal>(); // currency -> combined value bought
        for (int i = 0; i < candidates.size(); i++) {
            var c = candidates.get(i);
            var held = now.held(c.symbol());
            BigDecimal heldValue = held == null ? BigDecimal.ZERO : held.value();
            boolean hy = held != null && held.highYield() || highYield(c.reit(), c.yieldPercent(), l);
            BigDecimal costCombined = costs.get(i).multiply(a.rateToCombined());
            BigDecimal weightAfter = AdvisorCalculator.percent(heldValue.add(costCombined), after);
            BigDecimal limit = cap(c.kind(), hy, l);
            lines.add(new Line(c.symbol(), shares.get(i), costs.get(i), hy,
                    AdvisorCalculator.percent(heldValue, now.value()), weightAfter, limit));
            if (shares.get(i).signum() == 0) {
                continue;
            }
            if (excluded(c, l)) {
                violations.add(c.symbol() + " yields " + plain(c.yieldPercent()) + " %, above the "
                        + plain(l.maxStockYieldPercent()) + " % allowed for a single stock: never bought.");
            }
            if (limit != null && weightAfter != null && weightAfter.compareTo(limit) > 0) {
                violations.add(c.symbol() + " would be " + plain(weightAfter) + " % of all portfolios, above the "
                        + plain(limit) + " % limit for " + (c.kind() == Kind.FUND ? "one ETF or fund"
                        : hy ? "one high-yield stock" : "one single stock") + ".");
            }
            if (hy) {
                buysHighYield = true;
                highYieldBought = highYieldBought.add(costCombined);
            }
            bought.merge(c.currency(), costCombined, BigDecimal::add);
        }

        // High-yield holdings together.
        BigDecimal highYieldHeld = now.held().values().stream().filter(Held::highYield).map(Held::value)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal highYieldAfter = AdvisorCalculator.percent(highYieldHeld.add(highYieldBought), after);
        if (buysHighYield && l.maxHighYieldPercent() != null && highYieldAfter != null
                && highYieldAfter.compareTo(l.maxHighYieldPercent()) > 0) {
            violations.add("High-yield holdings would be " + plain(highYieldAfter) + " % of all portfolios, above the "
                    + plain(l.maxHighYieldPercent()) + " % limit.");
        }

        // Each currency other than the main one.
        var held = new TreeMap<String, BigDecimal>();
        now.held().values().forEach(h -> held.merge(h.currency(), h.value(), BigDecimal::add));
        bought.forEach((currency, v) -> held.putIfAbsent(currency, BigDecimal.ZERO));
        var currencies = new ArrayList<CurrencyShare>();
        held.forEach((currency, v) -> {
            boolean main = currency.equalsIgnoreCase(now.mainCurrency());
            BigDecimal share = AdvisorCalculator.percent(v.add(bought.getOrDefault(currency, BigDecimal.ZERO)), after);
            BigDecimal limit = main ? null : l.maxCurrencyPercent();
            currencies.add(new CurrencyShare(currency, AdvisorCalculator.percent(v, now.value()), share, limit));
            if (limit != null && bought.containsKey(currency) && share != null && share.compareTo(limit) > 0) {
                violations.add(currency + " would be " + plain(share) + " % of all portfolios, above the "
                        + plain(limit) + " % limit for one currency.");
            }
        });

        // The loan of the portfolio bought in: cash pays first.
        BigDecimal loanUsed = total.subtract(a.cashInBase()).max(BigDecimal.ZERO);
        BigDecimal ltvAfter = AdvisorCalculator.percent(a.loanInBase().add(loanUsed), a.holdingsValueInBase().add(total));
        if (loanUsed.signum() > 0 && a.maxLoanToValuePercent() != null && ltvAfter != null
                && ltvAfter.compareTo(a.maxLoanToValuePercent()) > 0) {
            violations.add("The loan-to-value would be " + plain(ltvAfter) + " %, above your maximum of "
                    + plain(a.maxLoanToValuePercent()) + " %.");
        }

        return new Evaluation(List.copyOf(lines), AdvisorCalculator.money(total), AdvisorCalculator.money(loanUsed),
                ltvAfter, AdvisorCalculator.percent(highYieldHeld, now.value()), highYieldAfter, List.copyOf(currencies),
                AdvisorCalculator.percent(now.annualDividends(), now.value()),
                AdvisorCalculator.percent(now.annualDividends().add(addedDividends), after), List.copyOf(violations));
    }

    // ---- cutting a plan to fit ----------------------------------------------------------------------------

    /**
     * @param shares      per candidate, in the AI's order; 0 = dropped
     * @param adjustments what was changed and why, for the AI and the user; empty when the plan fit as it was
     */
    record Allocation(List<BigDecimal> shares, List<String> adjustments) {
    }

    /**
     * Takes the candidates in the AI's order. Each gets the most whole shares, up to what the AI wanted, that
     * keep the whole plan so far within every limit; a stock that fits with no share is dropped. If anything was
     * cut, the money freed goes to the candidates that were not cut, in the same order, again only as far as the
     * limits allow.
     * Adding a stock only lowers the other stocks' weights, so a plan built this way never breaks a limit.
     */
    static Allocation allocate(Current now, Account a, List<Candidate> candidates, PortfolioLimits l) {
        var wanted = candidates.stream().map(Candidate::wantedShares).toList();
        if (evaluate(now, a, candidates, wanted, l).violations().isEmpty()) {
            return new Allocation(wanted, List.of()); // fits as it is: handed in again unchanged, it stays unchanged
        }
        var shares = new ArrayList<BigDecimal>();
        candidates.forEach(c -> shares.add(BigDecimal.ZERO));
        for (int i = 0; i < candidates.size(); i++) {
            if (!excluded(candidates.get(i), l)) {
                shares.set(i, mostThatFits(now, a, candidates, shares, i, BigDecimal.ZERO, candidates.get(i).wantedShares(), l));
            }
        }
        var cut = new boolean[candidates.size()];
        boolean anyCut = false;
        for (int i = 0; i < candidates.size(); i++) {
            cut[i] = shares.get(i).compareTo(candidates.get(i).wantedShares()) != 0;
            anyCut |= cut[i];
        }
        if (anyCut) {
            for (int i = 0; i < candidates.size(); i++) {
                var c = candidates.get(i);
                if (cut[i]) { // already at its limit, or never bought
                    continue;
                }
                BigDecimal left = a.budgetInBase().subtract(evaluate(now, a, candidates, shares, l).totalInBase());
                BigDecimal extra = left.signum() <= 0 ? BigDecimal.ZERO : left.divide(c.priceInBase(), 0, RoundingMode.DOWN);
                shares.set(i, mostThatFits(now, a, candidates, shares, i, shares.get(i), shares.get(i).add(extra), l));
            }
        }
        var adjustments = new ArrayList<String>();
        for (int i = 0; i < candidates.size(); i++) {
            var c = candidates.get(i);
            BigDecimal got = shares.get(i);
            if (got.compareTo(c.wantedShares()) == 0) {
                continue;
            }
            String change = c.symbol() + ": " + c.wantedShares().toPlainString() + " → " + got.toPlainString() + " shares";
            if (got.compareTo(c.wantedShares()) > 0) {
                adjustments.add(change + " (money freed by the limits).");
            } else if (excluded(c, l)) {
                adjustments.add(change + ". Dropped: it yields " + plain(c.yieldPercent()) + " %, above the "
                        + plain(l.maxStockYieldPercent()) + " % allowed for a single stock.");
            } else {
                var tried = new ArrayList<>(shares);
                tried.set(i, c.wantedShares());
                var why = evaluate(now, a, candidates, tried, l).violations();
                adjustments.add(change + (got.signum() == 0 ? ", dropped" : "") + ". "
                        + (why.isEmpty() ? "Limits of the whole plan." : String.join(" ", why)));
            }
        }
        return new Allocation(List.copyOf(shares), List.copyOf(adjustments));
    }

    /** The most shares of candidate i in [low, high] with no limit broken; low must fit. Binary search. */
    private static BigDecimal mostThatFits(Current now, Account a, List<Candidate> candidates, List<BigDecimal> shares,
                                           int i, BigDecimal low, BigDecimal high, PortfolioLimits l) {
        long lo = low.longValueExact();
        long hi = high.longValueExact();
        var trial = new ArrayList<>(shares);
        while (lo < hi) {
            long mid = lo + (hi - lo + 1) / 2;
            trial.set(i, BigDecimal.valueOf(mid));
            if (evaluate(now, a, candidates, trial, l).violations().isEmpty()) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return BigDecimal.valueOf(lo);
    }

    private static BigDecimal max(BigDecimal a, BigDecimal b) {
        return a == null ? b : b == null ? a : a.max(b);
    }

    private static BigDecimal min(BigDecimal a, BigDecimal b) {
        return a == null ? b : b == null ? a : a.min(b);
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }
}
