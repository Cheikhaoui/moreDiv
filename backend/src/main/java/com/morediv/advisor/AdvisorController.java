package com.morediv.advisor;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The assistant of one portfolio: its goals and its chats. Follow-up questions go to /api/advisor/sessions. */
@RestController
@RequestMapping("/api/portfolios/{portfolioId}/advisor")
class AdvisorController {

    private final AdvisorService service;

    AdvisorController(AdvisorService service) {
        this.service = service;
    }

    /** Whether the assistant is configured, the goals (oldest first) and the chats (most recent first). */
    @GetMapping
    AdvisorService.Overview overview(@PathVariable long portfolioId) {
        return service.overview(portfolioId);
    }

    @PostMapping("/goals")
    @ResponseStatus(HttpStatus.CREATED)
    GoalResponse addGoal(@PathVariable long portfolioId, @Valid @RequestBody GoalRequest request) {
        return service.addGoal(portfolioId, request);
    }

    @PutMapping("/goals/{goalId}")
    GoalResponse updateGoal(@PathVariable long portfolioId, @PathVariable long goalId,
                            @Valid @RequestBody GoalRequest request) {
        return service.updateGoal(portfolioId, goalId, request);
    }

    @DeleteMapping("/goals/{goalId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteGoal(@PathVariable long portfolioId, @PathVariable long goalId) {
        service.deleteGoal(portfolioId, goalId);
    }

    /** New chat with its first question. Calls the AI (paid, can take up to a minute). */
    @PostMapping("/sessions")
    SessionMessages startSession(@PathVariable long portfolioId, @Valid @RequestBody MessageRequest request) {
        return service.startPortfolioSession(portfolioId, request.content());
    }
}
