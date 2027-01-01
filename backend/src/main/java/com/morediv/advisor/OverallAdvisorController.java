package com.morediv.advisor;

import java.util.List;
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
 * goals, the monthly buy plan (make, edit, challenge, keep), and the endpoints shared by every chat: open one, ask a follow-up question,
 * delete it.
 */
@RestController
@RequestMapping("/api/advisor")
class OverallAdvisorController {

    private final AdvisorService service;
    private final BuyPlanService buyPlans;
    private final SavedBuyPlans savedPlans;

    OverallAdvisorController(AdvisorService service, BuyPlanService buyPlans, SavedBuyPlans savedPlans) {
        this.service = service;
        this.buyPlans = buyPlans;
        this.savedPlans = savedPlans;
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

    /** A plan as the user edited it (whole shares), with every figure computed in Java. No AI call. */
    @PostMapping("/buy-plan/evaluate")
    BuyPlanResponse evaluateBuyPlan(@Valid @RequestBody BuyPlanLines request) {
        return buyPlans.evaluate(request, null, null);
    }

    /**
     * The user challenges a plan with their version and a note; the AI agrees (and hands in the user's version)
     * or disagrees (and hands in its own), checked like a new plan. Calls the AI (paid, can take minutes).
     */
    @PostMapping("/buy-plan/challenge")
    BuyPlanResponse challengeBuyPlan(@Valid @RequestBody BuyPlanChallenge request) {
        return buyPlans.challenge(request);
    }

    /** The kept plans, newest month first. */
    @GetMapping("/buy-plans")
    List<SavedBuyPlanResponse.Summary> savedBuyPlans() {
        return savedPlans.list();
    }

    /** The plan kept for a month, e.g. 2027-01; 404 if none. */
    @GetMapping("/buy-plans/{month}")
    SavedBuyPlanResponse savedBuyPlan(@PathVariable String month) {
        return savedPlans.get(month);
    }

    /** Keeps the plan as this month's plan (replacing one saved earlier this month), priced at live prices. */
    @PutMapping("/buy-plans/current")
    SavedBuyPlanResponse saveBuyPlan(@Valid @RequestBody SaveBuyPlanRequest request) {
        return savedPlans.saveForThisMonth(request);
    }

    /** Deletes the plan only; what was bought from it stays in the portfolio. */
    @DeleteMapping("/buy-plans/{month}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteSavedBuyPlan(@PathVariable String month) {
        savedPlans.delete(month);
    }

    /**
     * Records stocks of the plan as bought (a BUY each in the plan's portfolio, adding the stock if it's new)
     * or skipped. All or nothing.
     */
    @PostMapping("/buy-plans/{month}/steps")
    SavedBuyPlanResponse executeSavedBuyPlan(@PathVariable String month, @Valid @RequestBody ExecutePlanRequest request) {
        return savedPlans.execute(month, request);
    }

    /** Puts a stock back to do; a buy is deleted from the portfolio again. */
    @DeleteMapping("/buy-plans/{month}/steps/{symbol}")
    SavedBuyPlanResponse undoSavedBuyPlanStep(@PathVariable String month, @PathVariable String symbol) {
        return savedPlans.undo(month, symbol);
    }
}
