package com.morediv.portfolio;

import java.math.BigDecimal;
import java.math.MathContext;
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

    /** Converts an amount with a rate (1 unit of its currency = rate units of the target), rounded to money scale. */
    static BigDecimal convert(BigDecimal amount, BigDecimal rate) {
        return LedgerCalculator.money(amount.multiply(rate));
    }

    /** loan / portfolio value in percent, 2 decimals; null when there is nothing to compare with. */
    static BigDecimal loanToValuePercent(BigDecimal loan, BigDecimal portfolioValue) {
        if (portfolioValue.signum() <= 0) {
            return null;
        }
        return loan.multiply(HUNDRED).divide(portfolioValue, 2, RoundingMode.HALF_EVEN);
    }

    /**
     * How far (in %) the portfolio value can fall before loan / value reaches {@code limitPercent}.
     * The loan stays the same when prices fall, so the limit is reached at value = loan / limit.
     * 0 when already at or above the limit; 100 without a loan; null without a portfolio value.
     */
    static BigDecimal maxDropPercent(BigDecimal loan, BigDecimal portfolioValue, BigDecimal limitPercent) {
        if (portfolioValue.signum() <= 0) {
            return null;
        }
        if (loan.signum() == 0) {
            return HUNDRED.setScale(2);
        }
        BigDecimal valueAtLimit = loan.multiply(HUNDRED).divide(limitPercent, MathContext.DECIMAL64);
        BigDecimal drop = portfolioValue.subtract(valueAtLimit).multiply(HUNDRED)
                .divide(portfolioValue, 2, RoundingMode.DOWN); // round toward the safe side
        return drop.signum() < 0 ? BigDecimal.ZERO.setScale(2) : drop;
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
