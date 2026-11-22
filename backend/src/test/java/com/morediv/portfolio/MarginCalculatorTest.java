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
}
