package com.morediv.shared;

import static org.assertj.core.api.Assertions.assertThat;

import com.morediv.TestcontainersConfiguration;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class JsonConfigTest {

    record Money(BigDecimal amount) {
    }

    @Autowired
    JsonMapper mapper;

    @Test
    void writesBigDecimalAsStringAndReadsBothForms() {
        assertThat(mapper.writeValueAsString(new Money(new BigDecimal("606.2500")))).isEqualTo("{\"amount\":\"606.2500\"}");
        assertThat(mapper.writeValueAsString(new Money(new BigDecimal("1E+1")))).isEqualTo("{\"amount\":\"10\"}");
        assertThat(mapper.readValue("{\"amount\":\"0.12345678\"}", Money.class).amount()).isEqualByComparingTo("0.12345678");
        assertThat(mapper.readValue("{\"amount\":12.5}", Money.class).amount()).isEqualByComparingTo("12.5");
    }
}
