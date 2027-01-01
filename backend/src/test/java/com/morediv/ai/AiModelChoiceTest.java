package com.morediv.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

class AiModelChoiceTest {

    private final AiModelChoice choice = new AiModelChoice();

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void withoutARequestOrHeaderItIsTheDefault() {
        assertThat(choice.current()).isEqualTo(AiModel.STANDARD);
        request(null);
        assertThat(choice.current()).isEqualTo(AiModel.DEFAULT);
    }

    @Test
    void theHeaderNamesAnOptionInAnyCase() {
        request("economy");
        assertThat(choice.current()).isEqualTo(AiModel.ECONOMY);
        request(" BEST ");
        assertThat(choice.current().modelId()).isEqualTo("claude-fable-5-2");
    }

    @Test
    void aRawModelIdOrUnknownNameIsRejected() {
        request("claude-fable-5-2");
        assertThatThrownBy(choice::current).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Unknown AI model option");
    }

    private static void request(String header) {
        var r = new MockHttpServletRequest();
        if (header != null) {
            r.addHeader(AiModelChoice.HEADER, header);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(r));
    }
}
