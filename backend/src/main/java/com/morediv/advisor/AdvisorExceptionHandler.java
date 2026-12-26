package com.morediv.advisor;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** The assistant's failures (AI down, refusal, ...) for every controller of this package. */
@RestControllerAdvice(basePackageClasses = AdvisorExceptionHandler.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class AdvisorExceptionHandler {

    @ExceptionHandler(AdvisorException.class)
    ProblemDetail advisorFailed(AdvisorException e) {
        return ProblemDetail.forStatusAndDetail(e.status(), e.getMessage());
    }
}
