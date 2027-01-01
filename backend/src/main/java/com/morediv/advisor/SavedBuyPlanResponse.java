package com.morediv.advisor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * A kept plan: the snapshot as saved, with the discussion and how far the user got in buying it.
 *
 * @param month       e.g. "2027-01"
 * @param savedAt     when it was last saved (its prices are from then)
 * @param portfolioId the portfolio it buys for; null once that portfolio is deleted (then it can't be bought)
 * @param steps       each stock of the plan, in the plan's order: bought (as really bought), skipped or to do
 */
record SavedBuyPlanResponse(String month, Instant savedAt, Long portfolioId, Execution execution, List<Step> steps,
                            BuyPlanResponse plan, List<SaveBuyPlanRequest.Entry> discussion) {

    /** NOT_STARTED: nothing bought or skipped. DONE: every stock bought or skipped; the plan is then closed. */
    enum Execution { NOT_STARTED, IN_PROGRESS, DONE }

    enum StepStatus { TO_DO, BOUGHT, SKIPPED }

    /**
     * For a bought stock, what the user really got; other fields are null otherwise.
     *
     * @param price    one share, in {@code currency} (the holding's currency; pounds for London)
     * @param cost     shares x price, in {@code currency}, without fees
     */
    record Step(String symbol, StepStatus status, LocalDate tradeDate, BigDecimal shares, BigDecimal price,
                String currency, BigDecimal cost) {
    }

    /** One month in the list of kept plans. */
    record Summary(String month, String portfolioName, String currency, BigDecimal totalCost, int stocks,
                   Execution execution, Instant savedAt) {
    }
}
