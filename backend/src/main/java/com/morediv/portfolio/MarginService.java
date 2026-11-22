package com.morediv.portfolio;

import com.morediv.shared.ApiErrors;
import java.math.RoundingMode;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
class MarginService {

    private final PortfolioService portfolios;
    private final MarginLoanRepository margins;

    MarginService(PortfolioService portfolios, MarginLoanRepository margins) {
        this.portfolios = portfolios;
        this.margins = margins;
    }

    @Transactional(readOnly = true)
    MarginLoanResponse.Overview overview(long portfolioId) {
        portfolios.requireOwned(portfolioId);
        var history = margins.findByPortfolioIdOrderByAsOfDesc(portfolioId).stream()
                .map(MarginLoanResponse::from)
                .toList();
        return new MarginLoanResponse.Overview(history.isEmpty() ? null : history.getFirst(), history);
    }

    /** Upsert by date: a second entry for the same day corrects the first instead of adding a duplicate. */
    MarginLoanResponse record(long portfolioId, MarginLoanRequest r) {
        var portfolio = portfolios.requireOwned(portfolioId);
        if (!portfolio.isMarginEnabled()) {
            throw ApiErrors.invalid("amount", "Margin is not enabled for this portfolio. Enable it under Edit first.");
        }
        var entry = margins.findByPortfolioIdAndAsOf(portfolioId, r.asOf())
                .orElseGet(() -> new MarginLoan(portfolioId, r.asOf()));
        // Normalize to the column scale so this response matches what a later GET reads back from the DB.
        entry.update(LedgerCalculator.money(r.amount()), r.currency(), r.annualRate().setScale(4, RoundingMode.HALF_EVEN),
                r.note() == null || r.note().isBlank() ? null : r.note().strip());
        return MarginLoanResponse.from(margins.saveAndFlush(entry));
    }

    void delete(long portfolioId, long entryId) {
        portfolios.requireOwned(portfolioId);
        var entry = margins.findByIdAndPortfolioId(entryId, portfolioId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Margin entry " + entryId + " not found"));
        margins.delete(entry);
    }
}
