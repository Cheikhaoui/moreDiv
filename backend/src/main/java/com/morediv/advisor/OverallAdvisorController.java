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

/**
 * The assistant on the portfolios page (chats about all portfolios together), the user's investor profile and
 * goals, the monthly buy plan, and the endpoints shared by every chat: open one, ask a follow-up question,
 * delete it.
 */
@RestController
@RequestMapping("/api/advisor")
class OverallAdvisorController {

    private final AdvisorService service;
    private final BuyPlanService buyPlans;

    OverallAdvisorController(AdvisorService service, BuyPlanService buyPlans) {
        this.service = service;
        this.buyPlans = buyPlans;
    }

    /** Whether the assistant is configured, the profile (null until set), all goals, the portfolios and the overall chats. */
    @GetMapping
    AdvisorService.OverallOverview overview() {
        return service.overallOverview();
    }

    @PutMapping("/profile")
    ProfileResponse saveProfile(@Valid @RequestBody ProfileRequest request) {
        return service.saveProfile(request);
    }

    /** A goal for all portfolios (portfolioId null) or for one portfolio. */
    @PostMapping("/goals")
    @ResponseStatus(HttpStatus.CREATED)
    GoalResponse addGoal(@Valid @RequestBody GoalRequest request) {
        return service.addGoal(request);
    }

    @PutMapping("/goals/{goalId}")
    GoalResponse updateGoal(@PathVariable long goalId, @Valid @RequestBody GoalRequest request) {
        return service.updateGoal(goalId, request);
    }

    @DeleteMapping("/goals/{goalId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteGoal(@PathVariable long goalId) {
        service.deleteGoal(goalId);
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

    /** How much a buy plan can spend: the cash plus the loan room at the target loan-to-value. No AI call. */
    @PostMapping("/buy-plan/budget")
    BuyPlanBudget buyPlanBudget(@Valid @RequestBody BuyPlanRequest request) {
        return buyPlans.budget(request);
    }

    /**
     * Stocks to buy with the budget, chosen and explained by the AI, checked and computed in Java.
     * Calls the AI (paid, can take a few minutes). Not saved.
     */
    @PostMapping("/buy-plan")
    BuyPlanResponse buyPlan(@Valid @RequestBody BuyPlanRequest request) {
        return buyPlans.plan(request);
    }
}
