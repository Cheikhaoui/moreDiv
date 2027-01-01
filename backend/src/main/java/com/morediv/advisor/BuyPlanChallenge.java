package com.morediv.advisor;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * The user challenges a plan: their version (shares changed, stocks added or removed) and a note for the AI.
 *
 * @param current    the plan being challenged, as last shown (the AI's, with its reasons and explanation)
 * @param mine       the user's version; the same as {@code current} when only the note is new
 * @param note       what the user wants the AI to know or reconsider
 * @param discussion earlier rounds of this challenge, oldest first
 */
record BuyPlanChallenge(@NotNull @Valid BuyPlanLines current,
                        @NotNull @Valid BuyPlanLines mine,
                        @Size(max = 4000) String note,
                        @Size(max = 20) List<@Valid Turn> discussion) {

    enum Role { USER, ASSISTANT }

    record Turn(@NotNull Role role, @NotNull @Size(max = 20_000) String content) {
    }
}
