package com.morediv.advisor;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/portfolios/{portfolioId}/advisor")
class AdvisorController {

    private final AdvisorService service;

    AdvisorController(AdvisorService service) {
        this.service = service;
    }

    /** Whether the assistant is configured, the goals (null until set) and the chat, oldest first. */
    @GetMapping
    AdvisorService.Overview overview(@PathVariable long portfolioId) {
        return service.overview(portfolioId);
    }

    @PutMapping("/goals")
    GoalResponse saveGoals(@PathVariable long portfolioId, @Valid @RequestBody GoalRequest request) {
        return service.saveGoals(portfolioId, request);
    }

    /** Ask a question. Calls the AI (paid, can take up to a minute); returns the saved question and answer. */
    @PostMapping("/messages")
    List<MessageResponse> ask(@PathVariable long portfolioId, @Valid @RequestBody MessageRequest request) {
        return service.ask(portfolioId, request.content());
    }

    @DeleteMapping("/messages")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clear(@PathVariable long portfolioId) {
        service.clear(portfolioId);
    }

    @ExceptionHandler(AdvisorException.class)
    ProblemDetail advisorFailed(AdvisorException e) {
        return ProblemDetail.forStatusAndDetail(e.status(), e.getMessage());
    }
}
