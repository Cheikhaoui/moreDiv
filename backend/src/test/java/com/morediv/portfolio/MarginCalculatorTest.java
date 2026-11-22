package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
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
}
