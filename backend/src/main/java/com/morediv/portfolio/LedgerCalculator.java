package com.morediv.portfolio;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * All portfolio money math, as pure functions: no Spring, no database, fully unit-tested.
 * The AI advisor will call these through tools; it never does the arithmetic itself.
 *
 * <p>Cost basis uses the <b>average cost</b> method: a sell removes a proportional share of the
 * cost basis, and buy fees are part of the cost basis.
 */
final class LedgerCalculator {

    /** Scale of the `amount` / money columns (numeric(19,4)). */
    static final int MONEY_SCALE = 4;
    /** Scale for intermediate divisions, well above any stored scale. */
    private static final int CALC_SCALE = 12;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_EVEN;

    private LedgerCalculator() {
    }

    /** One BUY or SELL of a single holding, as input to {@link #position}. */
    record Trade(long sequence, LocalDate date, TransactionType type, BigDecimal quantity, BigDecimal price, BigDecimal fee) {
        Trade {
            if (!type.isTrade()) {
                throw new IllegalArgumentException("Not a trade: " + type);
            }
        }
    }

    /**
     * @param quantity     shares held now
     * @param costBasis    total cost of the shares held now, incl. buy fees (holding currency)
     * @param averageCost  costBasis / quantity, or zero when nothing is held
     * @param realizedGain sum over all sells of (proceeds - fee - cost basis removed)
     */
    record Position(BigDecimal quantity, BigDecimal costBasis, BigDecimal averageCost, BigDecimal realizedGain) {
    }

    /** A sell that, at its date, exceeds the shares held. */
    static final class InsufficientQuantityException extends RuntimeException {
        final LocalDate date;
        final BigDecimal available;
        final BigDecimal requested;

        InsufficientQuantityException(LocalDate date, BigDecimal available, BigDecimal requested) {
            super("Cannot sell %s on %s: only %s held".formatted(
                    requested.stripTrailingZeros().toPlainString(), date, available.stripTrailingZeros().toPlainString()));
            this.date = date;
            this.available = available;
            this.requested = requested;
        }
    }

    /**
     * Replays a holding's trades in date order (ties broken by sequence, i.e. insertion order).
     *
     * @throws InsufficientQuantityException if any sell exceeds the position at that point
     */
    static Position position(Collection<Trade> trades) {
        var ordered = trades.stream()
                .sorted(Comparator.comparing(Trade::date).thenComparingLong(Trade::sequence))
                .toList();

        BigDecimal quantity = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        BigDecimal realized = BigDecimal.ZERO;

        for (Trade t : ordered) {
            BigDecimal gross = t.quantity().multiply(t.price());
            if (t.type() == TransactionType.BUY) {
                quantity = quantity.add(t.quantity());
                cost = cost.add(gross).add(t.fee());
            } else {
                int cmp = t.quantity().compareTo(quantity);
                if (cmp > 0) {
                    throw new InsufficientQuantityException(t.date(), quantity, t.quantity());
                }
                // Selling everything removes the whole cost exactly, so no rounding residue is left behind.
                BigDecimal costRemoved = cmp == 0
                        ? cost
                        : cost.multiply(t.quantity()).divide(quantity, CALC_SCALE, ROUNDING);
                realized = realized.add(gross).subtract(t.fee()).subtract(costRemoved);
                quantity = quantity.subtract(t.quantity());
                cost = cost.subtract(costRemoved);
            }
        }

        if (quantity.signum() == 0) {
            return new Position(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, money(realized));
        }
        BigDecimal averageCost = cost.divide(quantity, 8, ROUNDING);
        return new Position(plain(quantity), money(cost), averageCost, money(realized));
    }

    /**
     * Signed cash impact stored in `transaction.amount`.
     * Trades: computed from quantity x price and fee. Cash types: the caller's positive amount, signed by type.
     */
    static BigDecimal cashImpact(TransactionType type, BigDecimal quantity, BigDecimal price, BigDecimal fee, BigDecimal amount) {
        return money(switch (type) {
            case BUY -> quantity.multiply(price).add(fee).negate();
            case SELL -> quantity.multiply(price).subtract(fee);
            case DEPOSIT -> amount;
            case WITHDRAWAL, FEE, MARGIN_INTEREST -> amount.negate();
        });
    }

    /** One `amount` in one currency, as input to {@link #cashBalances}. */
    record CashMovement(String currency, BigDecimal amount) {
    }

    /** Cash per currency, sorted by currency code. A negative balance is a margin loan. */
    static Map<String, BigDecimal> cashBalances(List<CashMovement> movements) {
        var balances = new TreeMap<String, BigDecimal>();
        for (CashMovement m : movements) {
            balances.merge(m.currency(), m.amount(), BigDecimal::add);
        }
        balances.replaceAll((currency, balance) -> money(balance));
        return balances;
    }

    /**
     * Drops trailing zeros without switching to scientific notation:
     * {@code 10.00000000 -> 10}, never {@code 1E+1} (which is what stripTrailingZeros alone gives).
     */
    static BigDecimal plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    static BigDecimal money(BigDecimal value) {
        return value.setScale(MONEY_SCALE, ROUNDING);
    }
}
