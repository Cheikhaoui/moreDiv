package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ValuationCalculatorTest {

    @Test
    void gainWhenPriceIsAboveAverageCost() {
        // 10 KO bought for 601 (incl. fee), now 96.99
        var v = ValuationCalculator.value(new BigDecimal("10"), new BigDecimal("601.0000"), new BigDecimal("96.99"));

        assertThat(v.marketValue()).isEqualTo(new BigDecimal("969.9000"));
        assertThat(v.unrealizedGain()).isEqualTo(new BigDecimal("368.9000"));
        assertThat(v.unrealizedGainPercent()).isEqualTo(new BigDecimal("61.38")); // 368.9 / 601 = 61.380...%
    }

    @Test
    void lossIsNegative() {
        var v = ValuationCalculator.value(new BigDecimal("5"), new BigDecimal("3102.0000"), new BigDecimal("580"));

        assertThat(v.marketValue()).isEqualTo(new BigDecimal("2900.0000"));
        assertThat(v.unrealizedGain()).isEqualTo(new BigDecimal("-202.0000"));
        assertThat(v.unrealizedGainPercent()).isEqualTo(new BigDecimal("-6.51"));
    }

    @Test
    void fractionalSharesRoundToMoneyScale() {
        var v = ValuationCalculator.value(new BigDecimal("0.12345678"), new BigDecimal("10.0000"), new BigDecimal("100.005"));

        assertThat(v.marketValue()).isEqualTo(new BigDecimal("12.3463")); // 12.34629...
    }

    @Test
    void zeroCostBasisHasNoPercentage() {
        var v = ValuationCalculator.value(new BigDecimal("2"), BigDecimal.ZERO, new BigDecimal("10"));

        assertThat(v.unrealizedGain()).isEqualTo(new BigDecimal("20.0000"));
        assertThat(v.unrealizedGainPercent()).isNull();
    }

    @Test
    void weightIsAShareOfTheTotal() {
        assertThat(ValuationCalculator.weightPercent(new BigDecimal("883.7729"), new BigDecimal("6723.7729")))
                .isEqualTo(new BigDecimal("13.14"));
        assertThat(ValuationCalculator.weightPercent(BigDecimal.ONE, BigDecimal.ZERO)).isNull();
    }
}
