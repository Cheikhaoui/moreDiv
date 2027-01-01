package com.morediv.advisor;

import static org.assertj.core.api.Assertions.assertThat;

import com.morediv.advisor.BuyPlanCalculator.Account;
import com.morediv.advisor.BuyPlanCalculator.Candidate;
import com.morediv.advisor.BuyPlanCalculator.Kind;
import com.morediv.advisor.BuyPlanCalculator.Position;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Two portfolios worth 97,500 EUR together, shaped like a real case: the small margin portfolio (7,952 EUR)
 * holds LGEN.L, the large one holds EXSH.DE at 9.90 %; GBP is 39.07 % of everything.
 */
class BuyPlanCalculatorTest {

    /** 10 % per stock, 12 % per fund, 3 % per high-yield stock, 20 % high-yield, no stock over 10 % yield, high-yield from 8 %, 40 % per currency. */
    private static final PortfolioLimits LIMITS = new PortfolioLimits(bd("10"), bd("12"), bd("3"), bd("20"), bd("10"),
            bd("8"), bd("40"));

    private static final List<Position> POSITIONS = List.of(
            // margin portfolio: 7,952 EUR
            new Position("LGEN.L", "GBP", Kind.STOCK, false, bd("6.5"), bd("1092"), bd("71")),
            new Position("ZPRG.DE", "EUR", Kind.FUND, false, bd("3"), bd("6860"), bd("205.80")),
            // large portfolio: 89,548 EUR
            new Position("EXSH.DE", "EUR", Kind.FUND, false, bd("5"), bd("9652.50"), bd("482.63")),
            new Position("VOD.L", "GBP", Kind.STOCK, false, bd("7"), bd("37000"), bd("2590")),
            new Position("VGWD.DE", "EUR", Kind.FUND, false, bd("3"), bd("42895.50"), bd("1286.87")));

    private static final BuyPlanCalculator.Current NOW = BuyPlanCalculator.current("EUR", POSITIONS, LIMITS);

    /** The margin portfolio: 7,952 EUR, loan 2,058 EUR; plenty of cash, so the loan doesn't limit these tests. */
    private static Account account(String cash) {
        return new Account(bd("7952"), bd("2058"), bd(cash), bd(cash), bd("35"), BigDecimal.ONE);
    }

    @Test
    void weightsAreOfAllPortfoliosTogetherNotOfThePortfolioBoughtIn() {
        var lgen = candidate("LGEN.L", "GBP", Kind.STOCK, "6.5", "9", "10");

        var e = BuyPlanCalculator.evaluate(NOW, account("1000"), List.of(lgen), List.of(bd("10")), LIMITS);

        // 1,092 of 97,500 together = 1.12 % (it is 13.73 % of the margin portfolio alone)
        var line = e.lines().getFirst();
        assertThat(line.weightNowPercent()).isEqualTo("1.12");
        assertThat(line.weightAfterPercent()).isEqualTo("1.21"); // (1092 + 90) / (97500 + 90)
        assertThat(line.limitPercent()).isEqualTo("10");
        assertThat(e.violations()).isEmpty();
    }

    @Test
    void theSameSymbolInTwoPortfoliosIsAddedUp() {
        var now = BuyPlanCalculator.current("EUR", List.of(
                new Position("HSBA.L", "GBP", Kind.STOCK, false, bd("5"), bd("300"), bd("15")),
                new Position("hsba.l", "GBP", Kind.STOCK, false, bd("5"), bd("700"), bd("35")),
                new Position("VGWD.DE", "EUR", Kind.FUND, false, bd("3"), bd("9000"), bd("270"))), LIMITS);

        assertThat(now.held("HSBA.L").value()).isEqualByComparingTo("1000");
        assertThat(now.value()).isEqualByComparingTo("10000");
        var e = BuyPlanCalculator.evaluate(now, account("100"), List.of(candidate("HSBA.L", "GBP", Kind.STOCK, "5", "10", "0")),
                List.of(BigDecimal.ZERO), LIMITS);
        assertThat(e.lines().getFirst().weightNowPercent()).isEqualTo("10.00");
    }

    @Test
    void anEtfIsCutSoItsWeightAfterStaysWithinTwelvePercentAndTheMoneyGoesToTheNextStock() {
        var exsh = candidate("EXSH.DE", "EUR", Kind.FUND, "5", "20", "300");  // wants 6,000 EUR: 15.12 % after on its own
        var alv = candidate("ALV.DE", "EUR", Kind.STOCK, "4.4", "350", "5"); // wants 1,750 EUR

        var a = BuyPlanCalculator.allocate(NOW, account("8000"), List.of(exsh, alv), LIMITS);

        // (9652.50 + 20 k) / (97500 + 20 k) <= 12 % -> k <= 116
        assertThat(a.shares()).containsExactly(bd("116"), bd("16")); // ALV gets the money freed: 5 -> 16
        assertThat(a.adjustments().getFirst()).startsWith("EXSH.DE: 300 → 116 shares")
                .contains("14.35 % of all portfolios, above the 12 % limit for one ETF or fund"); // 300 shares with the final ALV
        assertThat(a.adjustments().get(1)).startsWith("ALV.DE: 5 → 16 shares (money freed");
        var e = BuyPlanCalculator.evaluate(NOW, account("8000"), List.of(exsh, alv), a.shares(), LIMITS);
        assertThat(e.lines().getFirst().weightNowPercent()).isEqualTo("9.90");
        assertThat(e.lines().getFirst().weightAfterPercent()).isEqualByComparingTo("11.36");
        assertThat(e.violations()).isEmpty();
    }

    @Test
    void aPlanThatWouldTakeGbpOverFortyPercentIsCutBack() {
        var hsba = candidate("HSBA.L", "GBP", Kind.STOCK, "5", "10", "500"); // GBP 39.07 % -> 42.04 %

        assertThat(BuyPlanCalculator.evaluate(NOW, account("5000"), List.of(hsba), List.of(bd("500")), LIMITS).violations())
                .containsExactly("GBP would be 42.04 % of all portfolios, above the 40 % limit for one currency.");
        var a = BuyPlanCalculator.allocate(NOW, account("5000"), List.of(hsba), LIMITS);

        assertThat(a.shares().getFirst()).isEqualByComparingTo("152");
        var e = BuyPlanCalculator.evaluate(NOW, account("5000"), List.of(hsba), a.shares(), LIMITS);
        assertThat(e.currencies()).filteredOn(c -> c.currency().equals("GBP")).singleElement()
                .satisfies(c -> assertThat(c.nowPercent()).isEqualTo("39.07"))
                .satisfies(c -> assertThat(c.afterPercent()).isLessThanOrEqualTo(bd("40")));
        assertThat(e.violations()).isEmpty();
    }

    @Test
    void aPlanThatPushesTheLoanToValueOverTheMaximumIsRejectedAndCut() {
        // Only 1,000 EUR cash but a 9,000 EUR budget: buying 8,000 borrows 7,000 -> LTV 56.78 %
        var account = new Account(bd("7952"), bd("2058"), bd("1000"), bd("9000"), bd("35"), BigDecimal.ONE);
        var fund = candidate("IQQA.DE", "EUR", Kind.FUND, "4", "20", "400");

        assertThat(BuyPlanCalculator.evaluate(NOW, account, List.of(fund), List.of(bd("400")), LIMITS).violations())
                .containsExactly("The loan-to-value would be 56.78 %, above your maximum of 35 %.");
        var a = BuyPlanCalculator.allocate(NOW, account, List.of(fund), LIMITS);
        // (2058 + 20 k - 1000) / (7952 + 20 k) <= 35 % -> k <= 132
        assertThat(a.shares().getFirst()).isEqualByComparingTo("132");
        assertThat(BuyPlanCalculator.evaluate(NOW, account, List.of(fund), a.shares(), LIMITS).loanToValueAfterPercent())
                .isLessThanOrEqualTo(bd("35"));
    }

    @Test
    void aSingleStockYieldingOverTheMaximumIsNeverBoughtAndHighYieldStocksGetTheirOwnLimit() {
        var agnc = candidate("AGNC", "USD", Kind.STOCK, "14", "9", "100");
        var arcc = candidate("ARCC", "USD", Kind.STOCK, "9", "18", "500"); // high-yield: 3 % per stock

        var a = BuyPlanCalculator.allocate(NOW, account("10000"), List.of(agnc, arcc), LIMITS);

        assertThat(a.shares().getFirst()).isEqualByComparingTo("0");
        assertThat(a.adjustments().getFirst()).contains("Dropped: it yields 14 %, above the 10 % allowed");
        var e = BuyPlanCalculator.evaluate(NOW, account("10000"), List.of(agnc, arcc), a.shares(), LIMITS);
        assertThat(e.lines().get(1).highYield()).isTrue();
        assertThat(e.lines().get(1).limitPercent()).isEqualTo("3");
        assertThat(e.lines().get(1).weightAfterPercent()).isLessThanOrEqualTo(bd("3"));
        assertThat(e.violations()).isEmpty();
    }

    @Test
    void highYieldHoldingsTogetherStayWithinTheirLimit() {
        var now = BuyPlanCalculator.current("EUR", List.of(
                new Position("QYLE.DE", "EUR", Kind.FUND, false, bd("11"), bd("1900"), bd("209")), // high-yield fund
                new Position("VGWD.DE", "EUR", Kind.FUND, false, bd("3"), bd("8100"), bd("243"))), LIMITS);
        var limits = new PortfolioLimits(null, bd("50"), null, bd("20"), null, bd("8"), null);
        var jgpi = candidate("JGPI.DE", "EUR", Kind.FUND, "8.5", "10", "100"); // high-yield too

        var a = BuyPlanCalculator.allocate(now, account("1000"), List.of(jgpi), limits);

        // (1900 + 10 k) / (10000 + 10 k) <= 20 % -> k <= 12
        assertThat(a.shares().getFirst()).isEqualByComparingTo("12");
        assertThat(BuyPlanCalculator.evaluate(now, account("1000"), List.of(jgpi), a.shares(), limits).highYieldAfterPercent())
                .isEqualTo("19.96");
    }

    @Test
    void withoutLimitsNothingIsCut() {
        var exsh = candidate("EXSH.DE", "EUR", Kind.FUND, "5", "20", "300");
        var a = BuyPlanCalculator.allocate(NOW, account("8000"), List.of(exsh), PortfolioLimits.NONE);
        assertThat(a.shares()).containsExactly(bd("300"));
        assertThat(a.adjustments()).isEmpty();
    }

    private static Candidate candidate(String symbol, String currency, Kind kind, String yield, String price, String shares) {
        BigDecimal p = bd(price);
        return new Candidate(symbol, currency, kind, false, bd(yield), p,
                p.multiply(bd(yield)).divide(bd("100")), bd(shares));
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
