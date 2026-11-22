package com.morediv.portfolio;

import com.morediv.shared.ApiErrors;
import java.math.BigDecimal;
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
        requireMargin(portfolioId);
        var entry = margins.findByPortfolioIdAndAsOf(portfolioId, r.asOf())
                .orElseGet(() -> new MarginLoan(portfolioId, r.asOf()));
        // Normalize to the column scale so this response matches what a later GET reads back from the DB.
        entry.update(LedgerCalculator.money(r.amount()), r.currency(), r.annualRate().setScale(4, RoundingMode.HALF_EVEN),
                r.note() == null || r.note().isBlank() ? null : r.note().strip());
        return MarginLoanResponse.from(margins.saveAndFlush(entry));
    }

    /**
     * Applies a borrow or repayment to the latest balance and records the result on {@code asOf}
     * (same-day entries are updated, so several changes on one day add up).
     */
    MarginLoanResponse change(long portfolioId, MarginChangeRequest r) {
        var portfolio = requireMargin(portfolioId);
        var latest = margins.findByPortfolioIdOrderByAsOfDesc(portfolioId).stream().findFirst();
        if (latest.isPresent() && r.asOf().isBefore(latest.get().getAsOf())) {
            throw ApiErrors.invalid("asOf", "Must be on or after the latest entry (" + latest.get().getAsOf()
                    + "). To fix an older entry, use Set balance.");
        }
        BigDecimal balance = latest.map(MarginLoan::getAmount).orElse(BigDecimal.ZERO);
        BigDecimal rate = r.annualRate() != null ? r.annualRate() : latest.map(MarginLoan::getAnnualRate).orElse(null);
        if (rate == null) {
            throw ApiErrors.invalid("annualRate", "Enter the interest rate for your first loan.");
        }
        BigDecimal newBalance;
        try {
            newBalance = MarginCalculator.balanceAfter(balance, r.type(), r.amount());
        } catch (MarginCalculator.RepayTooMuchException e) {
            throw ApiErrors.invalid("amount", "You can repay at most " + e.maximum().stripTrailingZeros().toPlainString()
                    + " (the current loan).");
        }
        String currency = latest.map(MarginLoan::getCurrency).orElse(portfolio.getBaseCurrency());
        var entry = latest.filter(l -> l.getAsOf().equals(r.asOf()))
                .orElseGet(() -> new MarginLoan(portfolioId, r.asOf()));
        String note = r.note() == null || r.note().isBlank() ? entry.getNote() : r.note().strip();
        entry.update(newBalance, currency, rate.setScale(4, RoundingMode.HALF_EVEN), note);
        return MarginLoanResponse.from(margins.saveAndFlush(entry));
    }

    private Portfolio requireMargin(long portfolioId) {
        var portfolio = portfolios.requireOwned(portfolioId);
        if (!portfolio.isMarginEnabled()) {
            throw ApiErrors.invalid("amount", "Margin is not enabled for this portfolio. Enable it under Edit first.");
        }
        return portfolio;
    }

    void delete(long portfolioId, long entryId) {
        portfolios.requireOwned(portfolioId);
        var entry = margins.findByIdAndPortfolioId(entryId, portfolioId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Margin entry " + entryId + " not found"));
        margins.delete(entry);
    }
}
