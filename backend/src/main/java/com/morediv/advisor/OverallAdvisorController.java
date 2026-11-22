package com.morediv.advisor;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The assistant on the portfolios page: one chat about all of the user's portfolios together. */
@RestController
@RequestMapping("/api/advisor")
class OverallAdvisorController {

    private final AdvisorService service;

    OverallAdvisorController(AdvisorService service) {
        this.service = service;
    }

    /** Whether the assistant is configured, each portfolio with its goals, and the chat, oldest first. */
    @GetMapping
    AdvisorService.OverallOverview overview() {
        return service.overallOverview();
    }

    /** Ask about all portfolios. Calls the AI (paid, can take up to a minute). */
    @PostMapping("/messages")
    List<MessageResponse> ask(@Valid @RequestBody MessageRequest request) {
        return service.askOverall(request.content());
    }

    @DeleteMapping("/messages")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clear() {
        service.clearOverall();
    }

    @ExceptionHandler(AdvisorException.class)
    ProblemDetail advisorFailed(AdvisorException e) {
        return ProblemDetail.forStatusAndDetail(e.status(), e.getMessage());
    }
}
