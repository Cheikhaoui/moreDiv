package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;

import com.morediv.portfolio.DividendCalculator.PerShare;
import com.morediv.portfolio.LedgerCalculator.Trade;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class DividendCalculatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 22);

    @Test
    void paysForSharesOwnedBeforeEachExDate() {
        var trades = List.of(
                trade(1, "2026-01-10", TransactionType.BUY, "100"),
                trade(2, "2026-03-13", TransactionType.BUY, "50"),   // the day BEFORE the ex-date: counts
                trade(3, "2026-06-12", TransactionType.SELL, "30"),  // ON the ex-date: still received for these
                trade(4, "2026-08-01", TransactionType.SELL, "20"));
        var dividends = List.of(
                perShare("2025-12-01", "0.51"),  // before the first buy: nothing
                perShare("2026-03-14", "0.53"),  // 150 shares
                perShare("2026-06-12", "0.53"),  // 150 shares (the sell is on the ex-date)
                perShare("2026-09-15", "0.53"),  // 100 shares
                perShare("2026-12-01", "0.53")); // future ex-date: not yet

        var received = DividendCalculator.received(trades, dividends, TODAY);

        assertThat(received.payments()).extracting(DividendCalculator.Payment::shares)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("150"), new BigDecimal("150"), new BigDecimal("100"));
        assertThat(received.payments().getFirst().amount()).isEqualTo(new BigDecimal("79.5000"));
        assertThat(received.total()).isEqualTo(new BigDecimal("212.0000")); // 79.50 + 79.50 + 53.00
    }

    @Test
    void nothingWhenFullySoldBeforeTheExDate() {
        var trades = List.of(trade(1, "2026-01-10", TransactionType.BUY, "10"), trade(2, "2026-02-01", TransactionType.SELL, "10"));

        var received = DividendCalculator.received(trades, List.of(perShare("2026-03-14", "0.53")), TODAY);

        assertThat(received.payments()).isEmpty();
        assertThat(received.total()).isEqualTo(new BigDecimal("0.0000"));
    }

    @Test
    void roundsEachPaymentAndTotalsTheRoundedAmounts() {
        // 160 x 0.073666997 = 11.78671952 -> 11.7867 (London: 7.3666997p already converted to pounds)
        var received = DividendCalculator.received(List.of(trade(1, "2025-01-10", TransactionType.BUY, "160")),
                List.of(perShare("2025-05-08", "0.073666997"), perShare("2025-08-14", "0.073562")), TODAY);

        assertThat(received.payments()).extracting(DividendCalculator.Payment::amount)
                .containsExactly(new BigDecimal("11.7867"), new BigDecimal("11.7699"));
        assertThat(received.total()).isEqualTo(new BigDecimal("23.5566"));
    }

    @Test
    void addsDividendsToValueAndGain() {
        var valuation = ValuationCalculator.value(new BigDecimal("10"), new BigDecimal("601"), new BigDecimal("96.99"));

        var total = DividendCalculator.withDividends(valuation, new BigDecimal("601"), new BigDecimal("21.20"));

        assertThat(total.valuePlusDividends()).isEqualTo(new BigDecimal("991.1000")); // 969.90 + 21.20
        assertThat(total.totalReturn()).isEqualTo(new BigDecimal("390.1000"));        // 368.90 + 21.20
        assertThat(total.totalReturnPercent()).isEqualTo(new BigDecimal("64.91"));
    }

    private static Trade trade(long seq, String date, TransactionType type, String qty) {
        return new Trade(seq, LocalDate.parse(date), type, new BigDecimal(qty), BigDecimal.ONE, BigDecimal.ZERO);
    }

    private static PerShare perShare(String exDate, String amount) {
        return new PerShare(LocalDate.parse(exDate), new BigDecimal(amount));
    }
}
