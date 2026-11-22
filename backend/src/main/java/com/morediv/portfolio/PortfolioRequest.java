package com.morediv.portfolio;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body for create (POST) and full update (PUT). */
record PortfolioRequest(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 50) String broker,
        @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter ISO currency code, e.g. EUR") String baseCurrency,
        Boolean marginEnabled) {

    /** Omitted means false. */
    boolean margin() {
        return Boolean.TRUE.equals(marginEnabled);
    }
}
