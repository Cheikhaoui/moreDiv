package com.morediv.advisor;

import java.math.BigDecimal;
import java.util.List;

/**
 * A buy plan: the stocks the AI (or the user) chose and why, with every figure computed in Java.
 *
 * @param cashUsed     new cash spent (it pays first)
 * @param loanUsed     borrowed for the rest; never above the budget's loan room
 * @param cashLeft     new cash not spent (whole shares only)
 * @param explanation  the AI's reasons for the plan, Markdown
 * @param model        the model that chose the plan, e.g. "Claude Opus 5.6"; null for the user's own version
 * @param verdict      after a challenge: AGREE (the AI took the user's version) or DISAGREE; null otherwise
 * @param warnings     the limits the plan breaks, or the budget it exceeds; only the user's own version can
 *                     have any (the AI's plans are always cut to fit)
 */
record BuyPlanResponse(BuyPlanBudget budget, List<Buy> buys, BigDecimal totalCost, BigDecimal cashUsed,
                       BigDecimal loanUsed, BigDecimal cashLeft, BigDecimal loanAfter,
                       BigDecimal loanToValueAfterPercent, BigDecimal extraAnnualInterest,
                       BigDecimal addedAnnualDividends, BigDecimal addedMonthlyDividends, AllPortfolios allPortfolios,
                       List<GoalImpact> goals, String explanation, String model, String verdict,
                       List<String> warnings, List<String> notes) {

    /**
     * @param fund               an ETF or other fund (else a single stock)
     * @param highYield          counts as high-yield under the profile's limits
     * @param price              one share in {@code priceCurrency}
     * @param priceInBase        one share in the base currency
     * @param weightNowPercent   the symbol's share of all portfolios together today
     * @param weightAfterPercent its share of all portfolios together after the whole plan
     * @param limitPercent       its weight limit; null = none
     */
    record Buy(String symbol, String name, boolean fund, boolean highYield, BigDecimal shares, BigDecimal price,
               String priceCurrency, BigDecimal priceInBase, BigDecimal cost, BigDecimal dividendYieldPercent,
               BigDecimal expectedMonthlyDividends, BigDecimal weightNowPercent, BigDecimal weightAfterPercent,
               BigDecimal limitPercent, String reason) {
    }

    /**
     * All portfolios together, before and after the whole plan, in {@code currency}.
     *
     * @param currencies each currency's share; the limit applies to all but the main one
     */
    record AllPortfolios(String currency, BigDecimal yieldNowPercent, BigDecimal yieldAfterPercent,
                         BigDecimal highYieldNowPercent, BigDecimal highYieldAfterPercent,
                         BigDecimal highYieldLimitPercent, List<BuyPlanCalculator.CurrencyShare> currencies,
                         PortfolioLimits limits) {
    }

    /**
     * A monthly income goal before and after the plan, in the goal's currency. For a goal of all portfolios
     * the income is all portfolios together.
     *
     * @param appliesTo "all portfolios" or "this portfolio"
     */
    record GoalImpact(String objective, String appliesTo, BigDecimal targetMonthlyIncome, String currency,
                      BigDecimal incomeBefore, BigDecimal progressBeforePercent, BigDecimal incomeAfter,
                      BigDecimal progressAfterPercent) {
    }
}
