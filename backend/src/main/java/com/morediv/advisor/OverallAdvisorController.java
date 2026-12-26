package com.morediv.advisor;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The assistant on the portfolios page (chats about all portfolios together), and the endpoints shared by
 * every chat: open one, ask a follow-up question, delete it.
 */
@RestController
@RequestMapping("/api/advisor")
class OverallAdvisorController {

    private final AdvisorService service;

    OverallAdvisorController(AdvisorService service) {
        this.service = service;
    }

    /** Whether the assistant is configured, each portfolio with its goals, and the overall chats. */
    @GetMapping
    AdvisorService.OverallOverview overview() {
        return service.overallOverview();
    }

    /** New chat about all portfolios with its first question. Calls the AI (paid, can take up to a minute). */
    @PostMapping("/sessions")
    SessionMessages startSession(@Valid @RequestBody MessageRequest request) {
        return service.startOverallSession(request.content());
    }

    /** A chat with all its messages, oldest first. */
    @GetMapping("/sessions/{sessionId}")
    SessionMessages session(@PathVariable long sessionId) {
        return service.session(sessionId);
    }

    /** Ask in an existing chat. Calls the AI; returns the saved question and answer. */
    @PostMapping("/sessions/{sessionId}/messages")
    SessionMessages ask(@PathVariable long sessionId, @Valid @RequestBody MessageRequest request) {
        return service.ask(sessionId, request.content());
    }

    @DeleteMapping("/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteSession(@PathVariable long sessionId) {
        service.deleteSession(sessionId);
    }
}
