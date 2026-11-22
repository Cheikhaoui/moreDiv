package com.morediv.advisor;

import java.math.BigDecimal;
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
}
