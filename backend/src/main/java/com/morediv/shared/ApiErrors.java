package com.morediv.shared;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Factory for business-rule errors that carry the same field -> message map as bean-validation errors. */
public final class ApiErrors {

    private ApiErrors() {
    }

    /** 422: the request is well-formed but breaks a rule (e.g. selling more shares than held). */
    public static ErrorResponseException invalid(Map<String, String> fieldErrors) {
        var detail = fieldErrors.size() == 1 ? fieldErrors.values().iterator().next() : "Validation failed";
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, detail);
        problem.setProperty("errors", fieldErrors);
        return new ErrorResponseException(HttpStatus.UNPROCESSABLE_CONTENT, problem, null);
    }

    public static ErrorResponseException invalid(String field, String message) {
        return invalid(Map.of(field, message));
    }
}
