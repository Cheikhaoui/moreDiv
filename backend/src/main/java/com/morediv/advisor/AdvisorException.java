package com.morediv.advisor;

import org.springframework.http.HttpStatus;

/** The assistant could not answer. The message is shown to the user as-is. */
class AdvisorException extends RuntimeException {

    private final HttpStatus status;

    AdvisorException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    HttpStatus status() {
        return status;
    }
}
