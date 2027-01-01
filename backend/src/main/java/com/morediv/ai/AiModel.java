package com.morediv.ai;

import java.math.BigDecimal;

/**
 * The models the user can choose from. Only these names are accepted from the browser, never a raw model id,
 * so nobody can pick an unknown or unexpectedly expensive model.
 *
 * <p>Prices are Anthropic's list prices in USD per million tokens (December 2026), shown to the user as a hint.
 *
 * @param effort          the API's effort level: how long the model thinks
 * @param refusalFallback whether the model supports the server-side fallback when a safety classifier declines
 */
public enum AiModel {

    ECONOMY("Economy", "Claude Haiku 5.5", "claude-haiku-5-5", "medium", false, "0.10", "0.50",
            "Very cheap and fast. Fine for simple questions."),
    BALANCED("Balanced", "Claude Sonnet 5.6", "claude-sonnet-5-6", "medium", true, "2.00", "10.00",
            "Cheap, good enough for most buy plans."),
    STANDARD("Standard", "Claude Opus 5.6", "claude-opus-5-6", "medium", true, "4.00", "20.00",
            "Careful answers at a moderate price."),
    BEST("Best", "Claude Fable 5.2", "claude-fable-5-2", "high", true, "8.00", "40.00",
            "The most capable. Slow and expensive.");

    public static final AiModel DEFAULT = STANDARD;

    private final String label;
    private final String displayName;
    private final String modelId;
    private final String effort;
    private final boolean refusalFallback;
    private final BigDecimal inputPricePerMillion;
    private final BigDecimal outputPricePerMillion;
    private final String description;

    AiModel(String label, String displayName, String modelId, String effort, boolean refusalFallback,
            String inputPrice, String outputPrice, String description) {
        this.label = label;
        this.displayName = displayName;
        this.modelId = modelId;
        this.effort = effort;
        this.refusalFallback = refusalFallback;
        this.inputPricePerMillion = new BigDecimal(inputPrice);
        this.outputPricePerMillion = new BigDecimal(outputPrice);
        this.description = description;
    }

    /** The option named by the browser; null or blank means {@link #DEFAULT}. */
    public static AiModel fromName(String name) {
        if (name == null || name.isBlank()) {
            return DEFAULT;
        }
        try {
            return valueOf(name.strip().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown AI model option: " + name.strip(), e);
        }
    }

    public String label() { return label; }
    public String displayName() { return displayName; }
    public String modelId() { return modelId; }
    public String effort() { return effort; }
    public boolean refusalFallback() { return refusalFallback; }
    public BigDecimal inputPricePerMillion() { return inputPricePerMillion; }
    public BigDecimal outputPricePerMillion() { return outputPricePerMillion; }
    public String description() { return description; }
}
