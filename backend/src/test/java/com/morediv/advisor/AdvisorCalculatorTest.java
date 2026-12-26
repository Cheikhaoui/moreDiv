package com.morediv.advisor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.morediv.advisor.AdvisorCalculator.PerShare;
import com.morediv.advisor.AdvisorCalculator.YearTotal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class AdvisorCalculatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 22);

    // KO-like quarterly dividends
    private static final List<PerShare> KO = List.of(
            d("2024-11-29", "0.485"), d("2025-03-14", "0.51"), d("2025-06-13", "0.51"), d("2025-09-15", "0.51"),
            d("2025-11-28", "0.51"), d("2026-03-13", "0.53"), d("2026-06-12", "0.53"), d("2026-09-15", "0.53"),
            d("2026-11-23", "0.53")); // announced, ex-date tomorrow

    @Test
    void trailingTwelveMonthsExcludesOlderAndFutureExDates() {
        // 2025-11-28 .. 2026-09-15; 2025-11-22 itself would be excluded, tomorrow too
        assertThat(AdvisorCalculator.trailingTwelveMonths(KO, TODAY)).isEqualByComparingTo("2.10");
    }

    @Test
    void incomeProgressConvertsTheIncomeToTheGoalCurrency() {
        // 300 USD a month at 0.9 EUR per USD = 270 EUR, of a 1000 EUR goal
        var p = AdvisorCalculator.incomeProgress(new BigDecimal("300"), new BigDecimal("0.9"), new BigDecimal("1000"));

        assertThat(p.estimatedMonthlyIncome()).isEqualTo("270.00");
        assertThat(p.progressPercent()).isEqualTo("27.00");
    }

    @Test
    void exDateExactlyOneYearAgoIsOutside() {
        var list = List.of(d("2025-11-22", "1"), d("2025-11-23", "2"), d("2026-11-22", "4"));
        assertThat(AdvisorCalculator.trailingTwelveMonths(list, TODAY)).isEqualByComparingTo("6");
    }

    @Test
    void yearsWithChangeAndPartialYear() {
        assertThat(AdvisorCalculator.byYear(KO, TODAY)).containsExactly(
                new YearTotal(2024, new BigDecimal("0.485"), 1, null, false),
                new YearTotal(2025, new BigDecimal("2.04"), 4, new BigDecimal("320.62"), false),
                new YearTotal(2026, new BigDecimal("1.59"), 3, new BigDecimal("-22.06"), true));
    }

    @Test
    void percentAndIncome() {
        assertThat(AdvisorCalculator.percent(new BigDecimal("2.10"), new BigDecimal("70"))).isEqualTo("3.00");
        assertThat(AdvisorCalculator.percent(BigDecimal.ONE, BigDecimal.ZERO)).isNull();
        assertThat(AdvisorCalculator.percent(null, BigDecimal.TEN)).isNull();
        // 10 shares x 2.10 USD x 0.9112 = 19.1352 EUR
        assertThat(AdvisorCalculator.annualIncome(BigDecimal.TEN, new BigDecimal("2.10"), new BigDecimal("0.9112")))
                .isEqualTo("19.14");
        assertThat(AdvisorCalculator.monthly(new BigDecimal("19.14"))).isEqualTo("1.60");
    }

    @Test
    void purchaseWithCashBuysWholeSharesAndKeepsTheLoan() {
        // 1000 EUR into KO at 70 USD, 1 USD = 0.9 EUR -> 63 EUR per share -> 15 shares = 945 EUR
        var p = AdvisorCalculator.purchase(new BigDecimal("1000"), new BigDecimal("70"), new BigDecimal("0.9"),
                new BigDecimal("2.10"), new BigDecimal("9000"), new BigDecimal("0"), new BigDecimal("2000"),
                false, new BigDecimal("5"));

        assertThat(p.priceInBase()).isEqualTo("63.0000");
        assertThat(p.shares()).isEqualByComparingTo("15");
        assertThat(p.cost()).isEqualTo("945.00");
        assertThat(p.unspent()).isEqualTo("55.00");
        assertThat(p.dividendYieldPercent()).isEqualTo("3.00");
        assertThat(p.expectedAnnualDividends()).isEqualTo("28.35"); // 15 x 2.10 x 0.9
        assertThat(p.holdingsValueAfter()).isEqualTo("9945.00");
        assertThat(p.loanAfter()).isEqualTo("2000.00");
        assertThat(p.loanToValueAfterPercent()).isEqualTo("20.11");
        assertThat(p.extraAnnualInterest()).isEqualTo("0.00");
        assertThat(p.weightAfterPercent()).isEqualTo("9.50");
    }

    @Test
    void purchaseWithTheLoanRaisesLoanToValueAndCostsInterest() {
        var p = AdvisorCalculator.purchase(new BigDecimal("1000"), new BigDecimal("70"), new BigDecimal("0.9"),
                new BigDecimal("2.10"), new BigDecimal("9000"), new BigDecimal("1000"), new BigDecimal("2000"),
                true, new BigDecimal("5"));

        assertThat(p.loanAfter()).isEqualTo("2945.00");
        assertThat(p.loanToValueAfterPercent()).isEqualTo("29.61"); // 2945 / 9945
        assertThat(p.extraAnnualInterest()).isEqualTo("47.25");     // 945 x 5 %
        assertThat(p.weightAfterPercent()).isEqualTo("19.56");      // (1000 + 945) / 9945
    }

    @Test
    void amountBelowOneShareBuysNothing() {
        var p = AdvisorCalculator.purchase(new BigDecimal("50"), new BigDecimal("70"), new BigDecimal("0.9"),
                BigDecimal.ZERO, new BigDecimal("9000"), BigDecimal.ZERO, BigDecimal.ZERO, true, null);

        assertThat(p.shares()).isEqualByComparingTo("0");
        assertThat(p.cost()).isEqualTo("0.00");
        assertThat(p.unspent()).isEqualTo("50.00");
        assertThat(p.extraAnnualInterest()).isNull();
    }

    @Test
    void rejectsNonPositiveAmountOrPrice() {
        assertThatThrownBy(() -> AdvisorCalculator.purchase(BigDecimal.ZERO, BigDecimal.TEN, BigDecimal.ONE,
                BigDecimal.ZERO, BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO, false, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AdvisorCalculator.purchase(BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ONE,
                BigDecimal.ZERO, BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO, false, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static PerShare d(String date, String amount) {
        return new PerShare(LocalDate.parse(date), new BigDecimal(amount));
    }

    @Test
    void combinesPortfoliosInOneCurrency() {
        // EUR portfolio + USD portfolio (1 USD = 0.9 EUR)
        var c = AdvisorCalculator.combine("EUR", List.of(
                new AdvisorCalculator.PortfolioTotals(new BigDecimal("10000"), new BigDecimal("2000"),
                        new BigDecimal("400"), BigDecimal.ONE),
                new AdvisorCalculator.PortfolioTotals(new BigDecimal("5000"), BigDecimal.ZERO,
                        new BigDecimal("200"), new BigDecimal("0.9"))));

        assertThat(c.holdingsValue()).isEqualTo("14500.00");
        assertThat(c.loan()).isEqualTo("2000.00");
        assertThat(c.netValue()).isEqualTo("12500.00");
        assertThat(c.loanToValuePercent()).isEqualTo("13.79");
        assertThat(c.estimatedAnnualDividendIncome()).isEqualTo("580.00");
        assertThat(c.estimatedMonthlyDividendIncome()).isEqualTo("48.33");
        assertThat(c.dividendYieldOnValuePercent()).isEqualTo("4.00");
    }

    @Test
    void unknownLoanMakesCombinedLoanUnknown() {
        var c = AdvisorCalculator.combine("EUR", List.of(
                new AdvisorCalculator.PortfolioTotals(BigDecimal.TEN, null, BigDecimal.ZERO, BigDecimal.ONE)));
        assertThat(c.loan()).isNull();
        assertThat(c.netValue()).isNull();
        assertThat(c.loanToValuePercent()).isNull();
    }

    @Test
    void exposureSumsTheSameStockAcrossPortfolios() {
        var e = AdvisorCalculator.exposure(List.of(
                java.util.Map.entry("KO", new BigDecimal("300")), java.util.Map.entry("ASML.AS", new BigDecimal("500")),
                java.util.Map.entry("KO", new BigDecimal("200"))));

        assertThat(e).extracting(AdvisorCalculator.Exposure::key).containsExactly("ASML.AS", "KO");
        assertThat(e.get(1).value()).isEqualTo("500.00");
        assertThat(e.get(1).weightPercent()).isEqualTo("50.00");
    }
}
