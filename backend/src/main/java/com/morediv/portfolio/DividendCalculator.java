package com.morediv.portfolio;

import com.morediv.portfolio.LedgerCalculator.Trade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Dividends earned by a holding, from the provider's per-share history and the user's trades.
 * Pure and unit-tested: the AI advisor will call this, never compute dividends itself.
 *
 * <p>Rule: you receive a dividend for the shares you owned at the end of the day before the ex-date,
 * i.e. shares bought before the ex-date and not sold before it. Amounts are gross (before withholding tax).
 */
final class DividendCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private DividendCalculator() {
    }

    /** One dividend per share, already in the holding's currency (pence converted to pounds by the caller). */
    record PerShare(LocalDate exDate, BigDecimal amount) {
    }

    /** @param amount shares x amount per share, rounded to money scale */
    record Payment(LocalDate exDate, BigDecimal shares, BigDecimal perShare, BigDecimal amount) {
    }

    /** @param total sum of the (rounded) payments, so it always matches the list */
    record Received(BigDecimal total, List<Payment> payments) {
    }

    static Received received(Collection<Trade> trades, List<PerShare> dividends, LocalDate today) {
        var payments = new ArrayList<Payment>();
        BigDecimal total = LedgerCalculator.money(BigDecimal.ZERO);
        for (var d : dividends) {
            if (d.exDate().isAfter(today)) {
                continue; // announced but not yet ex-dividend
            }
            BigDecimal shares = sharesHeldBefore(trades, d.exDate());
            if (shares.signum() <= 0) {
                continue;
            }
            BigDecimal amount = LedgerCalculator.money(shares.multiply(d.amount()));
            payments.add(new Payment(d.exDate(), LedgerCalculator.plain(shares), d.amount(), amount));
            total = total.add(amount);
        }
        return new Received(total, List.copyOf(payments));
    }

    /** Shares owned at the end of the day before {@code date}: trades strictly before it. */
    static BigDecimal sharesHeldBefore(Collection<Trade> trades, LocalDate date) {
        BigDecimal shares = BigDecimal.ZERO;
        for (var t : trades) {
            if (t.date().isBefore(date)) {
                shares = switch (t.type()) {
                    case BUY -> shares.add(t.quantity());
                    case SELL -> shares.subtract(t.quantity());
                    default -> shares;
                };
            }
        }
        return shares;
    }

    /**
     * Market value and gain including dividends received.
     *
     * @param totalReturn        unrealized gain + dividends
     * @param totalReturnPercent totalReturn as % of the cost basis; null when the cost basis is 0
     */
    record WithDividends(BigDecimal valuePlusDividends, BigDecimal totalReturn, BigDecimal totalReturnPercent) {
    }

    static WithDividends withDividends(ValuationCalculator.Valuation valuation, BigDecimal costBasis, BigDecimal dividends) {
        BigDecimal valuePlus = LedgerCalculator.money(valuation.marketValue().add(dividends));
        BigDecimal totalReturn = LedgerCalculator.money(valuation.unrealizedGain().add(dividends));
        BigDecimal percent = costBasis.signum() == 0
                ? null
                : totalReturn.multiply(HUNDRED).divide(costBasis, 2, RoundingMode.HALF_EVEN);
        return new WithDividends(valuePlus, totalReturn, percent);
    }
}
