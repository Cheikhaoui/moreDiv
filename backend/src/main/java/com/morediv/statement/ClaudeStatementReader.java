package com.morediv.statement;

import com.morediv.ai.AiModel;
import com.morediv.ai.AiModelChoice;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.ContentTooLargeException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaBase64ImageSource;
import com.anthropic.models.beta.messages.BetaBase64PdfSource;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaPlainTextSource;
import com.anthropic.models.beta.messages.BetaRequestDocumentBlock;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.beta.messages.StructuredMessage;
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Reads a statement with Claude (official Anthropic Java SDK). The API key comes only from the
 * ANTHROPIC_API_KEY environment variable, never from code or config files in git.
 */
@Component
class ClaudeStatementReader implements StatementReader {

    private static final Logger log = LoggerFactory.getLogger(ClaudeStatementReader.class);


    static final String SYSTEM_PROMPT = """
            You transcribe broker documents (statements, trade confirmations, exports, screenshots) into
            a list of stock trades for a personal portfolio app. The user reviews every row before saving.

            Rules:
            - Include only executed buys and sells of stocks, ETFs and funds.
            - Skip dividends, deposits, withdrawals, interest, currency conversions, corporate actions,
              options and futures. Mention what you skipped in `notes` (e.g. "Skipped 3 dividend lines").
            - Copy numbers exactly as written; only remove thousands separators and use "." as the decimal
              separator (e.g. "1.302,50" -> "1302.50"). Never calculate, round, convert or add up anything.
              If the price per share is not written, set price to null and explain in the trade's note.
            - Quantities are positive; a sell shown as a negative quantity becomes type SELL with the
              number without its minus sign. Fees are positive.
            - London prices in pence (GBX, GBp, "p") get priceCurrency GBX.
            - Dates as YYYY-MM-DD. If the day/month order is ambiguous, use the document's other dates to
              decide and say so in the note.
            - Copy the original row or line into `sourceText`.
            - If the document contains no trades, return an empty list and explain why in `notes`.
            """;

    private final String apiKey;
    private final AiModelChoice modelChoice;
    private volatile AnthropicClient client;

    ClaudeStatementReader(@Value("${ANTHROPIC_API_KEY:}") String apiKey, AiModelChoice modelChoice) {
        this.apiKey = apiKey;
        this.modelChoice = modelChoice;
    }

    @Override
    public StatementExtraction read(StatementDocument document) {
        DocumentContent content = DocumentContent.of(document); // validate the file before spending anything
        if (apiKey.isBlank()) {
            throw new StatementReaderUnavailableException(
                    "AI import is not set up: start the backend with the ANTHROPIC_API_KEY environment variable.", null);
        }

        var params = params(content, document.filename(), modelChoice.current());

        StructuredMessage<StatementExtraction> response;
        try {
            response = client().beta().messages().create(params);
        } catch (UnauthorizedException | PermissionDeniedException e) {
            throw new StatementReaderUnavailableException("The Anthropic API key was rejected. Check ANTHROPIC_API_KEY.", e);
        } catch (ContentTooLargeException e) {
            throw new UnsupportedDocumentException("The file is too large for the AI. Split it into smaller periods.", e);
        } catch (BadRequestException e) {
            log.warn("Claude rejected statement {}: {}", document.filename(), e.getMessage());
            throw new UnsupportedDocumentException("The AI could not read this file: " + e.getMessage(), e);
        } catch (AnthropicServiceException | AnthropicIoException e) { // 429, 5xx, network: worth retrying later
            log.warn("Claude unavailable for statement {}: {}", document.filename(), e.getMessage());
            throw new StatementReaderUnavailableException("The AI service is not available right now. Try again in a minute.", e);
        }

        // Check why the model stopped before reading the content: a cut-off answer is not valid JSON.
        var stop = response.rawMessage().stopReason().orElse(null);
        if (BetaStopReason.REFUSAL.equals(stop)) {
            throw new UnsupportedDocumentException("The AI declined to read this document.");
        }
        if (BetaStopReason.MAX_TOKENS.equals(stop) || BetaStopReason.MODEL_CONTEXT_WINDOW_EXCEEDED.equals(stop)) {
            throw new UnsupportedDocumentException("The document has too many trades for one import. Split it into smaller periods.");
        }
        return response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(text -> text.text())
                .findFirst()
                .orElseThrow(() -> new UnsupportedDocumentException("The AI returned no result for this document."));
    }

    /** Package-private so a test can check the request (and its JSON schema) without calling the API. */
    static StructuredMessageCreateParams<StatementExtraction> params(DocumentContent content, String filename,
                                                                     AiModel model) {
        var builder = MessageCreateParams.builder()
                .model(model.modelId())
                .maxTokens(32_000L)
                .system(SYSTEM_PROMPT);
        if (model.refusalFallback()) { // if a safety classifier declines, the API retries on a fallback model
            builder.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault();
        }
        return builder
                .outputConfig(StatementExtraction.class, BetaOutputConfig.Effort.of(model.effort()))
                .addUserMessageOfContentBlockParams(List.of(
                        block(content, filename),
                        BetaContentBlockParam.ofText("Extract the trades from this document.")))
                .build();
    }

    private static BetaContentBlockParam block(DocumentContent content, String filename) {
        String title = filename == null || filename.isBlank() ? "statement" : filename;
        return switch (content) {
            case DocumentContent.Pdf pdf -> BetaContentBlockParam.ofDocument(BetaRequestDocumentBlock.builder()
                    .source(BetaBase64PdfSource.builder().data(Base64.getEncoder().encodeToString(pdf.bytes())).build())
                    .title(title)
                    .build());
            case DocumentContent.Image image -> BetaContentBlockParam.ofImage(BetaBase64ImageSource.builder()
                    .mediaType(BetaBase64ImageSource.MediaType.of(image.mediaType()))
                    .data(Base64.getEncoder().encodeToString(image.bytes()))
                    .build());
            case DocumentContent.Text text -> BetaContentBlockParam.ofDocument(BetaRequestDocumentBlock.builder()
                    .source(BetaPlainTextSource.builder().data(text.text()).build())
                    .title(title)
                    .build());
        };
    }

    private AnthropicClient client() {
        AnthropicClient c = client;
        if (c == null) {
            synchronized (this) {
                if (client == null) {
                    client = AnthropicOkHttpClient.builder()
                            .apiKey(apiKey)
                            .timeout(Duration.ofMinutes(10)) // long PDFs can take a while
                            .maxRetries(2)
                            .build();
                }
                c = client;
            }
        }
        return c;
    }
}
