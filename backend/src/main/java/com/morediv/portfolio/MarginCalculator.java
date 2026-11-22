package com.morediv.portfolio;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Margin math as pure, unit-tested functions (the AI advisor will call these, never compute itself). */
final class MarginCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private MarginCalculator() {
    }

    /** Interest for one year at a constant balance: amount x rate% / 100, rounded to money scale. */
    static BigDecimal estimatedAnnualInterest(BigDecimal amount, BigDecimal annualRatePercent) {
        return LedgerCalculator.money(amount.multiply(annualRatePercent).divide(HUNDRED));
    }

    /**
     * The loan after borrowing more or repaying part of it.
     *
     * @param amount positive amount borrowed or repaid
     * @throws RepayTooMuchException if repaying more than the current loan
     */
    static BigDecimal balanceAfter(BigDecimal balance, LoanChange change, BigDecimal amount) {
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount must be positive: " + amount);
        }
        return switch (change) {
            case BORROW -> LedgerCalculator.money(balance.add(amount));
            case REPAY -> {
                if (amount.compareTo(balance) > 0) {
                    throw new RepayTooMuchException(LedgerCalculator.money(balance));
                }
                yield LedgerCalculator.money(balance.subtract(amount));
            }
        };
    }

    enum LoanChange { BORROW, REPAY }

    static final class RepayTooMuchException extends RuntimeException {
        private final BigDecimal maximum;

        RepayTooMuchException(BigDecimal maximum) {
            super("cannot repay more than the loan of " + maximum.toPlainString());
            this.maximum = maximum;
        }

        BigDecimal maximum() { return maximum; }
    }
}
