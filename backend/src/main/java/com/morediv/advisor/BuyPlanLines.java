package com.morediv.advisor;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * A plan as whole shares, as the user sees or edits it. The app prices it and computes every figure again:
 * no cost, weight or dividend from the browser is trusted.
 *
 * @param request     the budget it was made for
 * @param explanation why this plan (the AI's text, or the user's); may be empty for an edited version
 */
record BuyPlanLines(@NotNull @Valid BuyPlanRequest request,
                    @NotEmpty @Size(max = BuyPlanLines.MAX_LINES) List<@Valid Line> buys,
                    @Size(max = 20_000) String explanation) {

    static final int MAX_LINES = 10;

    /** @param reason why this stock; empty for one the user added */
    record Line(@NotBlank @Size(max = 20) @Pattern(regexp = "[A-Za-z0-9.\\-^=]+") String symbol,
                @Min(1) long shares,
                @Size(max = 2000) String reason) {
    }
}
