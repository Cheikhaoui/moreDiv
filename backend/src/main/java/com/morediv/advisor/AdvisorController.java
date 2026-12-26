package com.morediv.advisor;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The assistant of one portfolio: the goals that apply to it and its chats. Goals and the profile are edited
 * under /api/advisor; follow-up questions go to /api/advisor/sessions.
 */
@RestController
@RequestMapping("/api/portfolios/{portfolioId}/advisor")
class AdvisorController {

    private final AdvisorService service;

    AdvisorController(AdvisorService service) {
        this.service = service;
    }

    /** Whether the assistant is configured, the profile, the goals that apply and the chats (most recent first). */
    @GetMapping
    AdvisorService.Overview overview(@PathVariable long portfolioId) {
        return service.overview(portfolioId);
    }

    /** New chat with its first question. Calls the AI (paid, can take up to a minute). */
    @PostMapping("/sessions")
    SessionMessages startSession(@PathVariable long portfolioId, @Valid @RequestBody MessageRequest request) {
        return service.startPortfolioSession(portfolioId, request.content());
    }
}
