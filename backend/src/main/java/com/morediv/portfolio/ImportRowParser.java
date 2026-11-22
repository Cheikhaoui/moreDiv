package com.morediv.portfolio;

import com.morediv.statement.ExtractedTrade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns the AI's strings into typed values and says what could not be read. Pure and unit-tested:
 * the AI's output is never trusted, every value is parsed and checked here.
 */
final class ImportRowParser {

    private ImportRowParser() {
    }

    /** A parsed trade before it is matched to a holding. Unreadable fields are null. */
    record Parsed(LocalDate tradeDate, TransactionType type, String symbol, String name, String isin, String exchange,
                  String currency, BigDecimal quantity, BigDecimal price, String priceCurrency, BigDecimal fee,
                  List<String> warnings) {
    }

    static Parsed parse(ExtractedTrade t, LocalDate today) {
        var warnings = new ArrayList<String>();

        LocalDate date = null;
        try {
            date = t.tradeDate() == null ? null : LocalDate.parse(t.tradeDate().strip());
        } catch (DateTimeParseException e) {
            // reported below
        }
        if (date == null) {
            warnings.add("Date not readable" + quoted(t.tradeDate()) + ".");
        } else if (date.isAfter(today)) {
            warnings.add("Date " + date + " is in the future.");
        }

        TransactionType type = switch (upper(t.type())) {
            case "BUY", "BOUGHT", "B" -> TransactionType.BUY;
            case "SELL", "SOLD", "S" -> TransactionType.SELL;
            case null, default -> null;
        };
        if (type == null) {
            warnings.add("Buy or sell not readable" + quoted(t.type()) + ".");
        }

        BigDecimal quantity = decimal(t.quantity(), "Quantity", warnings);
        if (quantity != null && quantity.signum() <= 0) {
            warnings.add("Quantity must be positive" + quoted(t.quantity()) + ".");
            quantity = null;
        }
        BigDecimal price = decimal(t.price(), "Price", warnings);
        if (price != null && price.signum() < 0) {
            warnings.add("Price is negative" + quoted(t.price()) + ".");
            price = null;
        }
        BigDecimal fee = t.fee() == null || t.fee().isBlank() ? null : decimal(t.fee(), "Fee", warnings);
        if (fee != null && fee.signum() < 0) {
            fee = fee.negate(); // brokers often show fees as negative cash; the sign carries no information here
        }
        // Spreadsheets often hold computed values such as 61.2345678912345 (amount / quantity). Round them to
        // what the database stores: numeric(20,8) for quantity and price, numeric(19,4) for the fee.
        quantity = fitScale(quantity, 8);
        price = fitScale(price, 8);
        fee = fitScale(fee, 4);

        // Pence: Yahoo writes "GBp", brokers "GBX" or "p". The holding is then in pounds.
        String unit = t.priceCurrency() == null ? null : t.priceCurrency().strip();
        String priceCurrency = null;
        String currency;
        if (unit != null && (PriceUnits.isPence(unit) || unit.equals("p") || unit.equals("GBp"))) {
            currency = "GBP";
            priceCurrency = "GBX";
        } else if (unit != null && unit.matches("[A-Za-z]{3}")) {
            currency = unit.toUpperCase(Locale.ROOT);
        } else {
            currency = null;
            warnings.add("Currency not readable" + quoted(unit) + ".");
        }
        String feeCurrency = upper(t.feeCurrency());
        if (fee != null && feeCurrency != null && currency != null && !feeCurrency.equals(currency)
                && !(feeCurrency.equals("GBX") && currency.equals("GBP"))) {
            warnings.add("Fee is in " + feeCurrency + " but the trade is in " + currency + ". Enter the fee in " + currency + ".");
        }
        if (t.note() != null && !t.note().isBlank()) {
            warnings.add("AI note: " + t.note().strip());
        }

        String symbol = t.symbol() == null || t.symbol().isBlank() ? null : t.symbol().strip().toUpperCase(Locale.ROOT);
        String isin = t.isin() != null && t.isin().strip().matches("[A-Za-z]{2}[A-Za-z0-9]{9}[0-9]")
                ? t.isin().strip().toUpperCase(Locale.ROOT) : null;
        return new Parsed(date, type, symbol, blankToNull(t.name()), isin, blankToNull(t.exchange()), currency,
                quantity, price, priceCurrency, fee, List.copyOf(warnings));
    }

    private static BigDecimal decimal(String s, String label, List<String> warnings) {
        if (s == null || s.isBlank()) {
            warnings.add(label + " missing.");
            return null;
        }
        try {
            return new BigDecimal(s.strip().replace(" ", "").replace(" ", ""));
        } catch (NumberFormatException e) {
            warnings.add(label + " not readable" + quoted(s) + ".");
            return null;
        }
    }

    /** Rounds to {@code scale} decimals only when needed, so "10" stays "10" and not "10.00000000". */
    static BigDecimal fitScale(BigDecimal v, int scale) {
        if (v == null || v.scale() <= scale) {
            return v;
        }
        return v.setScale(scale, RoundingMode.HALF_EVEN);
    }

    private static String upper(String s) {
        return s == null || s.isBlank() ? null : s.strip().toUpperCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static String quoted(String s) {
        return s == null || s.isBlank() ? "" : " (\"" + s.strip() + "\")";
    }
}
