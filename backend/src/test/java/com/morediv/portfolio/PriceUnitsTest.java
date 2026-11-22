package com.morediv.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PriceUnitsTest {

    @Test
    void penceBecomePoundsForGbpHolding() {
        // HSBC at 1,302 pence = £13.02
        assertThat(PriceUnits.toHoldingCurrency(new BigDecimal("1302"), "GBX", "GBP")).isEqualTo(new BigDecimal("13.02"));
        assertThat(PriceUnits.toHoldingCurrency(new BigDecimal("1302.5"), "GBp", "GBP")).isEqualTo(new BigDecimal("13.025"));
        assertThat(PriceUnits.toHoldingCurrency(new BigDecimal("0.12345678"), "GBX", "GBP"))
                .isEqualTo(new BigDecimal("0.00123457")); // kept within the column's 8 decimals
    }

    @Test
    void sameOrMissingUnitLeavesPriceUnchanged() {
        assertThat(PriceUnits.toHoldingCurrency(new BigDecimal("13.02"), null, "GBP")).isEqualTo(new BigDecimal("13.02"));
        assertThat(PriceUnits.toHoldingCurrency(new BigDecimal("96.99"), "USD", "USD")).isEqualTo(new BigDecimal("96.99"));
    }

    @Test
    void rejectsUnitsThatDontBelongToTheHolding() {
        assertThatThrownBy(() -> PriceUnits.toHoldingCurrency(BigDecimal.ONE, "GBX", "USD"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("must be USD");
        assertThatThrownBy(() -> PriceUnits.toHoldingCurrency(BigDecimal.ONE, "EUR", "GBP"))
                .hasMessage("must be GBP or GBX (pence)");
    }
}
