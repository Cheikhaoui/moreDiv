package com.morediv.advisor;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * The plan to keep for this month, as whole shares; the app prices it and computes every figure again.
 *
 * @param model      who wrote the explanation, e.g. "Claude Opus 5.6"; null when the user edited the plan last
 * @param verdict    the AI's verdict after a challenge (AGREE or DISAGREE), if the explanation is one
 * @param discussion the challenge rounds that led to it, oldest first
 */
record SaveBuyPlanRequest(@NotNull @Valid BuyPlanLines plan,
                          @Size(max = 40) String model,
                          @Pattern(regexp = "AGREE|DISAGREE") String verdict,
                          @Size(max = 40) List<@Valid Entry> discussion) {

    /** One message of the challenge: the user's note, or the AI's reply with its verdict. */
    record Entry(@NotNull BuyPlanChallenge.Role role, @NotNull @Size(max = 20_000) String content,
                 @Size(max = 40) String model, @Pattern(regexp = "AGREE|DISAGREE") String verdict) {
    }
}
