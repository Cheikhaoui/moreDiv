package com.morediv.portfolio;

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

@RestController
@RequestMapping("/api/portfolios/{portfolioId}/margin")
class MarginController {

    private final MarginService service;
    private final MarginMetricsService metrics;

    MarginController(MarginService service, MarginMetricsService metrics) {
        this.service = service;
        this.metrics = metrics;
    }

    /** Loan-to-value, yearly interest and drawdown cushion, in the portfolio's base currency (live prices). */
    @GetMapping("/metrics")
    MarginMetricsResponse metrics(@PathVariable long portfolioId) {
        return metrics.metrics(portfolioId);
    }

    /** The current loan (newest entry) plus the full history, newest first. */
    @GetMapping
    MarginLoanResponse.Overview overview(@PathVariable long portfolioId) {
        return service.overview(portfolioId);
    }

    @PostMapping
    MarginLoanResponse record(@PathVariable long portfolioId, @Valid @RequestBody MarginLoanRequest request) {
        return service.record(portfolioId, request);
    }

    /** Borrow more or repay: the new balance is computed from the latest entry. */
    @PostMapping("/changes")
    MarginLoanResponse change(@PathVariable long portfolioId, @Valid @RequestBody MarginChangeRequest request) {
        return service.change(portfolioId, request);
    }

    @DeleteMapping("/{entryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long portfolioId, @PathVariable long entryId) {
        service.delete(portfolioId, entryId);
    }
}
