package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;

import com.morediv.statement.ExtractedTrade;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ImportRowParserTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 22);

    @Test
    void parsesACompleteTrade() {
        var p = ImportRowParser.parse(trade("2026-01-10", "BUY", "ko", "10", "60.25", "USD", "1.00"), TODAY);

        assertThat(p.tradeDate()).isEqualTo(LocalDate.of(2026, 1, 10));
        assertThat(p.type()).isEqualTo(TransactionType.BUY);
        assertThat(p.symbol()).isEqualTo("KO");
        assertThat(p.currency()).isEqualTo("USD");
        assertThat(p.priceCurrency()).isNull();
        assertThat(p.quantity()).isEqualByComparingTo("10");
        assertThat(p.price()).isEqualByComparingTo("60.25");
        assertThat(p.fee()).isEqualByComparingTo("1");
        assertThat(p.warnings()).isEmpty();
    }

    @Test
    void penceMeansAPoundHoldingWithPriceInGbx() {
        for (String unit : new String[] {"GBX", "GBp", "p"}) {
            var p = ImportRowParser.parse(trade("2026-01-10", "SOLD", "HSBA", "160", "1302", unit, null), TODAY);
            assertThat(p.currency()).isEqualTo("GBP");
            assertThat(p.priceCurrency()).isEqualTo("GBX");
            assertThat(p.type()).isEqualTo(TransactionType.SELL);
            assertThat(p.fee()).isNull();
        }
    }

    @Test
    void roundsComputedSpreadsheetValuesToTheStoredDecimals() {
        var p = ImportRowParser.parse(trade("2026-01-10", "BUY", "KO", "3.123456789", "61.23456789123", "USD",
                "1.234567"), TODAY);

        assertThat(p.quantity()).isEqualTo("3.12345679");
        assertThat(p.price()).isEqualTo("61.23456789");
        assertThat(p.fee()).isEqualTo("1.2346");
        assertThat(p.warnings()).isEmpty();
    }

    @Test
    void negativeFeeIsMadePositive() {
        var p = ImportRowParser.parse(trade("2026-01-10", "BUY", "KO", "10", "60", "USD", "-1.5"), TODAY);
        assertThat(p.fee()).isEqualByComparingTo("1.5");
    }

    @Test
    void unreadableValuesBecomeNullWithAWarningEach() {
        var p = ImportRowParser.parse(trade("10 Jan", "transfer", "KO", "ten", null, "dollars", null), TODAY);

        assertThat(p.tradeDate()).isNull();
        assertThat(p.type()).isNull();
        assertThat(p.quantity()).isNull();
        assertThat(p.price()).isNull();
        assertThat(p.currency()).isNull();
        assertThat(p.warnings()).containsExactly(
                "Date not readable (\"10 Jan\").",
                "Buy or sell not readable (\"transfer\").",
                "Quantity not readable (\"ten\").",
                "Price missing.",
                "Currency not readable (\"dollars\").");
    }

    @Test
    void warnsAboutFutureDatesNegativeQuantitiesFeeCurrencyAndAiNotes() {
        var t = new ExtractedTrade("2026-12-01", "SELL", "KO", null, null, null, "-5", "60", "USD", "2", "EUR",
                "row", "Price looks unusual");

        var p = ImportRowParser.parse(t, TODAY);

        assertThat(p.quantity()).isNull();
        assertThat(p.warnings()).containsExactly(
                "Date 2026-12-01 is in the future.",
                "Quantity must be positive (\"-5\").",
                "Fee is in EUR but the trade is in USD. Enter the fee in USD.",
                "AI note: Price looks unusual");
    }

    private static ExtractedTrade trade(String date, String type, String symbol, String qty, String price,
                                        String unit, String fee) {
        return new ExtractedTrade(date, type, symbol, null, null, null, qty, price, unit, fee, null, "row", null);
    }
}
