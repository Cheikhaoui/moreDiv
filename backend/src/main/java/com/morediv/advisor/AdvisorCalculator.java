package com.morediv.advisor;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Dividend yield, income estimates and purchase simulations. Pure and unit-tested; the AI only reads the results. */
final class AdvisorCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    private AdvisorCalculator() {
    }

    /** A dividend per share, in the same currency as the price it is compared with. */
    record PerShare(LocalDate exDate, BigDecimal amount) {
    }

    /** Dividends per share with an ex-date in the last 12 months: after today minus one year, up to today. */
    static BigDecimal trailingTwelveMonths(List<PerShare> dividends, LocalDate today) {
        LocalDate from = today.minusYears(1);
        return dividends.stream()
                .filter(d -> d.exDate().isAfter(from) && !d.exDate().isAfter(today))
                .map(PerShare::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** {@code part} as a percentage of {@code whole}, 2 decimals; null when either is missing or whole is not positive. */
    static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        if (part == null || whole == null || whole.signum() <= 0) {
            return null;
        }
        return part.multiply(HUNDRED).divide(whole, 2, RoundingMode.HALF_EVEN);
    }

    /** Amounts shown to the user: 2 decimals. */
    static BigDecimal money(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_EVEN);
    }

    /**
     * Dividends per share for each calendar year, oldest first.
     *
     * @param changePercent change against the previous year; null for the first year or after a year without dividends
     * @param partialYear   the current year, which is not over yet
     */
    record YearTotal(int year, BigDecimal perShare, int payments, BigDecimal changePercent, boolean partialYear) {
    }

    static List<YearTotal> byYear(List<PerShare> dividends, LocalDate today) {
        Map<Integer, BigDecimal> totals = new TreeMap<>();
        Map<Integer, Integer> counts = new TreeMap<>();
        for (var d : dividends) {
            if (d.exDate().isAfter(today)) {
                continue;
            }
            totals.merge(d.exDate().getYear(), d.amount(), BigDecimal::add);
            counts.merge(d.exDate().getYear(), 1, Integer::sum);
        }
        var result = new ArrayList<YearTotal>();
        BigDecimal previous = null;
        for (var e : totals.entrySet()) {
            BigDecimal change = previous == null || previous.signum() == 0
                    ? null
                    : e.getValue().subtract(previous).multiply(HUNDRED).divide(previous, 2, RoundingMode.HALF_EVEN);
            result.add(new YearTotal(e.getKey(), e.getValue(), counts.get(e.getKey()), change, e.getKey() == today.getYear()));
            previous = e.getValue();
        }
        return result;
    }

    /** shares x dividend per share x exchange rate: a year of dividends at the last 12 months' rate, in base currency. */
    static BigDecimal annualIncome(BigDecimal shares, BigDecimal perShareLastYear, BigDecimal rateToBase) {
        return money(shares.multiply(perShareLastYear).multiply(rateToBase));
    }

    static BigDecimal monthly(BigDecimal annual) {
        return annual.divide(TWELVE, 2, RoundingMode.HALF_EVEN);
    }

    /**
     * What buying for {@code amount} (base currency) would do. Whole shares only, fees not included.
     *
     * @param priceInBase              one share in the base currency, 4 decimals
     * @param unspent                  amount - cost
     * @param expectedAnnualDividends  shares x last 12 months' dividends, in base currency
     * @param loanAfter                the loan after the purchase (higher when funded with the loan)
     * @param extraAnnualInterest      interest on the borrowed part; 0 when paid with cash, null if the rate is unknown
     * @param weightAfterPercent       the stock's share of the portfolio after the purchase
     */
    record Purchase(BigDecimal priceInBase, BigDecimal shares, BigDecimal cost, BigDecimal unspent,
                    BigDecimal dividendYieldPercent, BigDecimal expectedAnnualDividends,
                    BigDecimal holdingsValueAfter, BigDecimal loanAfter, BigDecimal loanToValueAfterPercent,
                    BigDecimal extraAnnualInterest, BigDecimal weightAfterPercent) {
    }

    static Purchase purchase(BigDecimal amount, BigDecimal price, BigDecimal rateToBase, BigDecimal perShareLastYear,
                             BigDecimal holdingsValue, BigDecimal currentValueOfStock, BigDecimal loan,
                             boolean fundedWithLoan, BigDecimal loanRatePercent) {
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        if (price.signum() <= 0) {
            throw new IllegalArgumentException("price must be positive");
        }
        BigDecimal priceInBase = price.multiply(rateToBase);
        BigDecimal shares = amount.divide(priceInBase, 0, RoundingMode.DOWN);
        BigDecimal cost = money(shares.multiply(priceInBase));
        BigDecimal valueAfter = holdingsValue.add(cost);
        BigDecimal loanAfter = fundedWithLoan ? loan.add(cost) : loan;
        BigDecimal interest;
        if (!fundedWithLoan) {
            interest = money(BigDecimal.ZERO);
        } else if (loanRatePercent == null) {
            interest = null;
        } else {
            interest = money(cost.multiply(loanRatePercent).divide(HUNDRED, 4, RoundingMode.HALF_EVEN));
        }
        return new Purchase(
                priceInBase.setScale(4, RoundingMode.HALF_EVEN),
                shares,
                cost,
                money(amount.subtract(cost)),
                percent(perShareLastYear, price),
                annualIncome(shares, perShareLastYear, rateToBase),
                money(valueAfter),
                money(loanAfter),
                percent(loanAfter, valueAfter),
                interest,
                percent(currentValueOfStock.add(cost), valueAfter));
    }

    // ---- Buy plan -------------------------------------------------------------------------------------------

    /**
     * How much can be borrowed on top of new cash so that, after buying with both, the loan-to-value is at most
     * {@code targetPercent}. Buying with cash X and a new loan B gives (loan + B) / (value + X + B) <= t, so
     * B <= (t * (value + X) - loan) / (1 - t). Rounded down to cents (the safe side); 0 when the loan-to-value
     * would still be at or above the target.
     */
    static BigDecimal loanRoom(BigDecimal holdingsValue, BigDecimal loan, BigDecimal cash, BigDecimal targetPercent) {
        if (targetPercent.signum() < 0 || targetPercent.compareTo(HUNDRED) >= 0) {
            throw new IllegalArgumentException("target loan-to-value must be from 0 to below 100: " + targetPercent);
        }
        BigDecimal t = targetPercent.divide(HUNDRED, MathContext.DECIMAL64);
        BigDecimal room = t.multiply(holdingsValue.add(cash)).subtract(loan)
                .divide(BigDecimal.ONE.subtract(t), 2, RoundingMode.DOWN);
        return room.signum() > 0 ? room : BigDecimal.ZERO.setScale(2);
    }

    /**
     * One stock of a buy plan.
     *
     * @param amount             what to spend on it, base currency
     * @param price              one share, in the stock's currency
     * @param rateToBase         1 unit of the stock's currency in the base currency
     * @param perShareLastYear   dividends per share over the last 12 months, in the stock's currency
     * @param currentValueInBase what the portfolio already holds of it
     */
    record PlanItem(String symbol, BigDecimal amount, BigDecimal price, BigDecimal rateToBase,
                    BigDecimal perShareLastYear, BigDecimal currentValueInBase) {
    }

    /** @param weightAfterPercent the stock's share of the portfolio after the whole plan */
    record PlannedPurchase(String symbol, BigDecimal priceInBase, BigDecimal shares, BigDecimal cost,
                           BigDecimal dividendYieldPercent, BigDecimal expectedAnnualDividends,
                           BigDecimal expectedMonthlyDividends, BigDecimal weightAfterPercent) {
    }

    /**
     * @param cashUsed               the new cash spent (it pays first)
     * @param loanUsed               the rest, borrowed
     * @param cashLeft               new cash not spent (whole shares only)
     * @param extraAnnualInterest    on loanUsed; null if the loan rate is unknown
     * @param addedMonthlyDividends  addedAnnualDividends / 12
     */
    record Plan(List<PlannedPurchase> purchases, BigDecimal totalCost, BigDecimal cashUsed, BigDecimal loanUsed,
                BigDecimal cashLeft, BigDecimal holdingsValueAfter, BigDecimal loanAfter,
                BigDecimal loanToValueAfterPercent, BigDecimal extraAnnualInterest, BigDecimal addedAnnualDividends,
                BigDecimal addedMonthlyDividends) {
    }

    /**
     * Several purchases in one portfolio, whole shares only, paid with the new cash first and the loan for the
     * rest. A stock whose amount is below one share gets 0 shares; the caller decides what to do with it.
     * Fees are not included.
     */
    static Plan plan(List<PlanItem> items, BigDecimal cash, BigDecimal holdingsValue, BigDecimal loan,
                     BigDecimal loanRatePercent) {
        record Bought(PlanItem item, BigDecimal priceInBase, BigDecimal shares, BigDecimal cost) {
        }
        var bought = new ArrayList<Bought>();
        BigDecimal total = BigDecimal.ZERO;
        for (var i : items) {
            if (i.amount().signum() <= 0 || i.price().signum() <= 0) {
                throw new IllegalArgumentException("amount and price must be positive: " + i.symbol());
            }
            BigDecimal priceInBase = i.price().multiply(i.rateToBase());
            BigDecimal shares = i.amount().divide(priceInBase, 0, RoundingMode.DOWN);
            BigDecimal cost = money(shares.multiply(priceInBase));
            bought.add(new Bought(i, priceInBase, shares, cost));
            total = total.add(cost);
        }
        BigDecimal cashUsed = total.min(cash);
        BigDecimal loanUsed = total.subtract(cashUsed);
        BigDecimal valueAfter = holdingsValue.add(total);
        BigDecimal loanAfter = loan.add(loanUsed);
        BigDecimal interest;
        if (loanUsed.signum() == 0) {
            interest = money(BigDecimal.ZERO);
        } else if (loanRatePercent == null) {
            interest = null;
        } else {
            interest = money(loanUsed.multiply(loanRatePercent).divide(HUNDRED, 4, RoundingMode.HALF_EVEN));
        }
        var purchases = new ArrayList<PlannedPurchase>();
        BigDecimal dividends = BigDecimal.ZERO;
        for (var b : bought) {
            BigDecimal annual = annualIncome(b.shares(), b.item().perShareLastYear(), b.item().rateToBase());
            dividends = dividends.add(annual);
            purchases.add(new PlannedPurchase(b.item().symbol(), b.priceInBase().setScale(4, RoundingMode.HALF_EVEN),
                    b.shares(), b.cost(), percent(b.item().perShareLastYear(), b.item().price()), annual, monthly(annual),
                    percent(b.item().currentValueInBase().add(b.cost()), valueAfter)));
        }
        dividends = money(dividends);
        return new Plan(List.copyOf(purchases), money(total), money(cashUsed), money(loanUsed),
                money(cash.subtract(cashUsed)), money(valueAfter), money(loanAfter), percent(loanAfter, valueAfter),
                interest, dividends, monthly(dividends));
    }

    /**
     * A monthly income goal after adding dividends.
     *
     * @param beforeInGoalCurrency the estimated monthly income counted for the goal today, in the goal's currency
     * @param addedMonthly         the added monthly dividends, in the base currency
     * @param rateToGoal           1 unit of the base currency in the goal's currency
     */
    static IncomeProgress incomeProgressAfter(BigDecimal beforeInGoalCurrency, BigDecimal addedMonthly,
                                              BigDecimal rateToGoal, BigDecimal target) {
        BigDecimal after = money(beforeInGoalCurrency.add(addedMonthly.multiply(rateToGoal)));
        return new IncomeProgress(after, percent(after, target));
    }

    /**
     * One portfolio's totals, in its base currency, for {@link #combine}.
     *
     * @param loan          null if the loan could not be converted (then the combined loan is unknown too)
     * @param rateToCombined 1 unit of the portfolio's base currency in the combined currency
     */
    record PortfolioTotals(BigDecimal holdingsValue, BigDecimal loan, BigDecimal estimatedAnnualDividends,
                           BigDecimal rateToCombined) {
    }

    /** All portfolios together in one currency. Loan, net value and loan-to-value are null if any loan is unknown. */
    record Combined(String currency, BigDecimal holdingsValue, BigDecimal loan, BigDecimal netValue,
                    BigDecimal loanToValuePercent, BigDecimal estimatedAnnualDividendIncome,
                    BigDecimal estimatedMonthlyDividendIncome, BigDecimal dividendYieldOnValuePercent) {
    }

    /**
     * Progress towards a monthly income goal whose target is in another currency than the income.
     *
     * @param monthlyIncome  estimated monthly dividend income, in its own currency
     * @param rateToGoal     1 unit of the income's currency in the goal's currency
     * @param target         the goal's monthly income, in the goal's currency
     */
    static IncomeProgress incomeProgress(BigDecimal monthlyIncome, BigDecimal rateToGoal, BigDecimal target) {
        BigDecimal inGoalCurrency = money(monthlyIncome.multiply(rateToGoal));
        return new IncomeProgress(inGoalCurrency, percent(inGoalCurrency, target));
    }

    /** @param estimatedMonthlyIncome in the goal's currency */
    record IncomeProgress(BigDecimal estimatedMonthlyIncome, BigDecimal progressPercent) {
    }

    static Combined combine(String currency, List<PortfolioTotals> portfolios) {
        BigDecimal value = BigDecimal.ZERO;
        BigDecimal loan = BigDecimal.ZERO;
        BigDecimal dividends = BigDecimal.ZERO;
        boolean loanKnown = true;
        for (var p : portfolios) {
            value = value.add(p.holdingsValue().multiply(p.rateToCombined()));
            dividends = dividends.add(p.estimatedAnnualDividends().multiply(p.rateToCombined()));
            if (p.loan() == null) {
                loanKnown = false;
            } else {
                loan = loan.add(p.loan().multiply(p.rateToCombined()));
            }
        }
        value = money(value);
        dividends = money(dividends);
        BigDecimal combinedLoan = loanKnown ? money(loan) : null;
        return new Combined(currency, value, combinedLoan,
                combinedLoan == null ? null : value.subtract(combinedLoan),
                combinedLoan == null ? null : percent(combinedLoan, value),
                dividends, monthly(dividends), percent(dividends, value));
    }

    /** A stock's or currency's share of all portfolios together. */
    record Exposure(String key, BigDecimal value, BigDecimal weightPercent) {
    }

    /** Sums the values per key (e.g. the same stock held in two portfolios); largest first. */
    static List<Exposure> exposure(List<Map.Entry<String, BigDecimal>> values) {
        Map<String, BigDecimal> totals = new TreeMap<>();
        values.forEach(e -> totals.merge(e.getKey(), e.getValue(), BigDecimal::add));
        BigDecimal total = totals.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return totals.entrySet().stream()
                .map(e -> new Exposure(e.getKey(), money(e.getValue()), percent(e.getValue(), total)))
                .sorted((a, b) -> b.value().compareTo(a.value()))
                .toList();
    }
}
