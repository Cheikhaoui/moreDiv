package com.morediv.advisor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * A kept plan: the snapshot as saved, with the discussion.
 *
 * @param month   e.g. "2027-01"
 * @param savedAt when it was last saved (its prices are from then)
 */
record SavedBuyPlanResponse(String month, Instant savedAt, BuyPlanResponse plan, List<SaveBuyPlanRequest.Entry> discussion) {

    /** One month in the list of kept plans. */
    record Summary(String month, String portfolioName, String currency, BigDecimal totalCost, int stocks,
                   Instant savedAt) {
    }
}
