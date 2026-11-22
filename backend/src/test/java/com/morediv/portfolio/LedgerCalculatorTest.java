package com.morediv.portfolio;

import static com.morediv.portfolio.TransactionType.BUY;
import static com.morediv.portfolio.TransactionType.SELL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import com.morediv.portfolio.LedgerCalculator.CashMovement;
import com.morediv.portfolio.LedgerCalculator.InsufficientQuantityException;
import com.morediv.portfolio.LedgerCalculator.Trade;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LedgerCalculatorTest {

    private final AtomicLong seq = new AtomicLong();

    @Nested
    class Positions {

        @Test
        void noTradesIsEmpty() {
            var p = LedgerCalculator.position(List.of());

            // Field by field: BigDecimal.equals (and so record equals) treats 0 and 0.0000 as different.
            assertThat(p.quantity()).isEqualByComparingTo("0");
            assertThat(p.costBasis()).isEqualByComparingTo("0");
            assertThat(p.averageCost()).isEqualByComparingTo("0");
            assertThat(p.realizedGain()).isEqualByComparingTo("0");
        }

        @Test
        void buysAverageTheirCostIncludingFees() {
            var p = LedgerCalculator.position(List.of(
                    buy("2026-01-10", "10", "50", "1"),     // cost 501
                    buy("2026-02-10", "10", "60", "1")));   // cost 601 -> 1102 for 20

            assertThat(p.quantity()).isEqualByComparingTo("20");
            assertThat(p.costBasis()).isEqualByComparingTo("1102.0000");
            assertThat(p.averageCost()).isEqualByComparingTo("55.10");
            assertThat(p.realizedGain()).isEqualByComparingTo("0");
        }

        @Test
        void partialSellRemovesProportionalCostAndRealizesGain() {
            var p = LedgerCalculator.position(List.of(
                    buy("2026-01-10", "10", "50", "0"),
                    buy("2026-02-10", "10", "70", "0"),      // 20 @ avg 60, cost 1200
                    sell("2026-03-10", "5", "80", "2")));    // removes 300; proceeds 400 - 2

            assertThat(p.quantity()).isEqualByComparingTo("15");
            assertThat(p.costBasis()).isEqualByComparingTo("900");
            assertThat(p.averageCost()).isEqualByComparingTo("60");  // average cost unchanged by a sell
            assertThat(p.realizedGain()).isEqualByComparingTo("98"); // 400 - 2 - 300
        }

        @Test
        void sellingEverythingLeavesNoResidue() {
            var p = LedgerCalculator.position(List.of(
                    buy("2026-01-10", "3", "10", "0"),   // cost 30, avg 10
                    buy("2026-01-11", "3", "10.01", "0"), // cost 60.03 for 6
                    sell("2026-02-01", "1", "11", "0"),
                    sell("2026-02-02", "5", "11", "0")));

            assertThat(p.quantity()).isEqualByComparingTo("0");
            assertThat(p.costBasis()).isEqualByComparingTo("0");
            assertThat(p.averageCost()).isEqualByComparingTo("0");
            // total proceeds 66 - total cost 60.03, exact despite the 1/3-share intermediate division
            assertThat(p.realizedGain()).isEqualByComparingTo("5.97");
        }

        @Test
        void wholeQuantitiesStayPlainNotScientific() {
            var p = LedgerCalculator.position(List.of(buy("2026-01-10", "10.00000000", "60", "0")));

            // stripTrailingZeros() alone would give 1E+1, which toString() prints as "1E+1".
            assertThat(p.quantity().toString()).isEqualTo("10");
        }

        @Test
        void supportsFractionalShares() {
            var p = LedgerCalculator.position(List.of(buy("2026-01-10", "0.12345678", "100", "0")));

            assertThat(p.quantity()).isEqualByComparingTo("0.12345678");
            assertThat(p.costBasis()).isEqualByComparingTo("12.3457"); // rounded to money scale
            assertThat(p.averageCost()).isEqualByComparingTo("100");
        }

        @Test
        void replaysInDateOrderNotInputOrder() {
            // A backdated buy entered after the sell still makes the sell valid.
            var p = LedgerCalculator.position(List.of(
                    sell("2026-03-01", "5", "20", "0"),
                    buy("2026-01-01", "10", "10", "0")));

            assertThat(p.quantity()).isEqualByComparingTo("5");
            assertThat(p.realizedGain()).isEqualByComparingTo("50");
        }

        @Test
        void sameDayTradesUseInsertionOrder() {
            var buyFirst = buy("2026-01-01", "10", "10", "0");
            var sellSecond = sell("2026-01-01", "10", "12", "0");

            assertThat(LedgerCalculator.position(List.of(sellSecond, buyFirst)).quantity()).isEqualByComparingTo("0");
        }

        @Test
        void rejectsSellingMoreThanHeldAtThatDate() {
            var trades = List.of(
                    buy("2026-01-01", "10", "10", "0"),
                    sell("2026-02-01", "8", "10", "0"),
                    sell("2026-03-01", "5", "10", "0"), // only 2 left here
                    buy("2026-04-01", "10", "10", "0"));

            assertThatThrownBy(() -> LedgerCalculator.position(trades))
                    .isInstanceOfSatisfying(InsufficientQuantityException.class, e -> {
                        assertThat(e.date).isEqualTo(LocalDate.parse("2026-03-01"));
                        assertThat(e.available).isEqualByComparingTo("2");
                        assertThat(e.requested).isEqualByComparingTo("5");
                    })
                    .hasMessage("Cannot sell 5 on 2026-03-01: only 2 held");
        }
    }

    @Nested
    class CashImpact {

        @ParameterizedTest
        @CsvSource({
                "BUY,     10, 60.5,  1.25,     , -606.2500",
                "SELL,    10, 60.5,  1.25,     ,  603.7500",
                "BUY,     0.333, 3.33333, 0,   ,   -1.1100",   // 1.10999889 rounds half-even to money scale
                "DEPOSIT,   ,     ,     , 5000 , 5000.0000",
                "WITHDRAWAL,,     ,     , 100  , -100.0000",
                "FEE,       ,     ,     , 2.5  ,   -2.5000",
                "MARGIN_INTEREST, , ,   , 12.34,  -12.3400",
        })
        void signsAndRoundsByType(TransactionType type, BigDecimal qty, BigDecimal price, BigDecimal fee,
                                  BigDecimal amount, BigDecimal expected) {
            assertThat(LedgerCalculator.cashImpact(type, qty, price, fee, amount)).isEqualTo(expected);
        }
    }

    @Nested
    class Cash {

        @Test
        void sumsPerCurrencyAndAllowsNegativeMarginBalance() {
            var balances = LedgerCalculator.cashBalances(List.of(
                    new CashMovement("EUR", new BigDecimal("1000")),
                    new CashMovement("USD", new BigDecimal("-606.25")),
                    new CashMovement("EUR", new BigDecimal("-2.5")),
                    new CashMovement("USD", new BigDecimal("100"))));

            assertThat(balances).containsExactly(
                    entry("EUR", new BigDecimal("997.5000")),
                    entry("USD", new BigDecimal("-506.2500")));
        }
    }

    private Trade buy(String date, String qty, String price, String fee) {
        return trade(BUY, date, qty, price, fee);
    }

    private Trade sell(String date, String qty, String price, String fee) {
        return trade(SELL, date, qty, price, fee);
    }

    private Trade trade(TransactionType type, String date, String qty, String price, String fee) {
        return new Trade(seq.incrementAndGet(), LocalDate.parse(date), type,
                new BigDecimal(qty), new BigDecimal(price), new BigDecimal(fee));
    }
}
