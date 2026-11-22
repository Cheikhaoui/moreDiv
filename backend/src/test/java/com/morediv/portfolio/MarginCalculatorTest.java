package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.morediv.portfolio.MarginCalculator.LoanChange;
import com.morediv.portfolio.MarginCalculator.RepayTooMuchException;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MarginCalculatorTest {

    @ParameterizedTest
    @CsvSource({
            "10000,   5.83,   583.0000",
            "12345.67, 6.125, 756.1723",   // 756.17228875 rounds half-even to money scale
            "0,       5,      0.0000",
            "5000,    0,      0.0000",
    })
    void estimatesOneYearOfInterest(BigDecimal amount, BigDecimal ratePercent, BigDecimal expected) {
        assertThat(MarginCalculator.estimatedAnnualInterest(amount, ratePercent)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "10000, BORROW, 2500,  12500.0000",
            "0,     BORROW, 1000,  1000.0000",
            "10000, REPAY,  4000,  6000.0000",
            "10000, REPAY,  10000, 0.0000",     // fully repaid
    })
    void borrowingAddsAndRepayingSubtracts(BigDecimal balance, LoanChange change, BigDecimal amount, BigDecimal expected) {
        assertThat(MarginCalculator.balanceAfter(balance, change, amount)).isEqualTo(expected);
    }

    @Test
    void cannotRepayMoreThanTheLoan() {
        assertThatThrownBy(() -> MarginCalculator.balanceAfter(new BigDecimal("500"), LoanChange.REPAY, new BigDecimal("500.01")))
                .isInstanceOfSatisfying(RepayTooMuchException.class,
                        e -> assertThat(e.maximum()).isEqualByComparingTo("500"));
    }

    @Test
    void amountMustBePositive() {
        assertThatThrownBy(() -> MarginCalculator.balanceAfter(BigDecimal.TEN, LoanChange.BORROW, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "10000, 50000, 20.00",
            "10000, 30000, 33.33",
            "0,     50000, 0.00",
    })
    void loanToValueIsLoanDividedByPortfolioValue(BigDecimal loan, BigDecimal value, BigDecimal expected) {
        assertThat(MarginCalculator.loanToValuePercent(loan, value)).isEqualTo(expected);
    }

    @Test
    void loanToValueIsUnknownWithoutPortfolioValue() {
        assertThat(MarginCalculator.loanToValuePercent(BigDecimal.TEN, BigDecimal.ZERO)).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            // loan, value, limit %, max drop %
            "10000, 50000, 30, 33.33",   // limit reached at 33,333.33: a 33.333...% fall, rounded down
            "10000, 50000, 50, 60.00",   // at 20,000
            "10000, 50000, 20, 0.00",    // already exactly at the limit
            "20000, 50000, 30, 0.00",    // already above the limit (40 %)
            "0,     50000, 30, 100.00",  // no loan: nothing to reach
    })
    void maxDropBeforeReachingALoanToValueLimit(BigDecimal loan, BigDecimal value, BigDecimal limit, BigDecimal expected) {
        assertThat(MarginCalculator.maxDropPercent(loan, value, limit)).isEqualTo(expected);
    }

    @Test
    void convertsWithRateToMoneyScale() {
        assertThat(MarginCalculator.convert(new BigDecimal("969.90"), new BigDecimal("0.9112"))).isEqualTo(new BigDecimal("883.7729"));
    }
}
