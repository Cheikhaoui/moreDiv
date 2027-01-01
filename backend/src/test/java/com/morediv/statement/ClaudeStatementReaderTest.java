package com.morediv.statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.morediv.ai.AiModel;
import com.morediv.ai.AiModelChoice;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** No network: checks the request we would send, and that a missing key fails before any call. */
class ClaudeStatementReaderTest {

    @Test
    void buildsAStructuredRequestWithTheDocument() {
        var params = ClaudeStatementReader.params(new DocumentContent.Text("Date,Symbol\n2026-01-10,KO"), "trades.csv",
                AiModel.DEFAULT);

        var raw = params.rawParams();
        assertThat(raw.model().asString()).isEqualTo("claude-opus-5-6");
        assertThat(raw.messages()).hasSize(1);
        // The JSON schema derived from StatementExtraction is part of the request.
        assertThat(raw.outputConfig()).isPresent();
        assertThat(raw.outputConfig().get().format()).isPresent();
    }

    @Test
    void withoutApiKeyItFailsClearlyAndOnlyAfterCheckingTheFile() {
        var reader = new ClaudeStatementReader("", new AiModelChoice());

        assertThatThrownBy(() -> reader.read(new StatementDocument("x.docx", null, new byte[] {'P', 'K', 3, 4})))
                .isInstanceOf(UnsupportedDocumentException.class);
        assertThatThrownBy(() -> reader.read(new StatementDocument("t.csv", null, "a,b".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(StatementReaderUnavailableException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY");
    }
}
