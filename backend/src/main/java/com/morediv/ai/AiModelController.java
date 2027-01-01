package com.morediv.ai;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The model options for the picker in the app header. */
@RestController
@RequestMapping("/api/ai/models")
class AiModelController {

    /**
     * @param id the name to send in the {@value AiModelChoice#HEADER} header
     * @param inputPricePerMillion  USD per million tokens read
     * @param outputPricePerMillion USD per million tokens written (thinking included)
     */
    record Option(String id, String label, String model, String description, BigDecimal inputPricePerMillion,
                  BigDecimal outputPricePerMillion, boolean isDefault) {
    }

    @GetMapping
    List<Option> models() {
        return Arrays.stream(AiModel.values())
                .map(m -> new Option(m.name(), m.label(), m.displayName(), m.description(), m.inputPricePerMillion(),
                        m.outputPricePerMillion(), m == AiModel.DEFAULT))
                .toList();
    }
}
