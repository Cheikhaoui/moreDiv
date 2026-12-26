package com.morediv.advisor;

import java.math.BigDecimal;
import java.util.List;

/**
 * A buy plan: the stocks the AI chose and why, with every figure computed in Java. Not saved.
 *
 * @param cashUsed     new cash spent (it pays first)
 * @param loanUsed     borrowed for the rest; never above the budget's loan room
 * @param cashLeft     new cash not spent (whole shares only)
 * @param explanation  the AI's reasons for the plan, Markdown
 */
record BuyPlanResponse(BuyPlanBudget budget, List<Buy> buys, BigDecimal totalCost, BigDecimal cashUsed,
                       BigDecimal loanUsed, BigDecimal cashLeft, BigDecimal loanAfter,
                       BigDecimal loanToValueAfterPercent, BigDecimal extraAnnualInterest,
                       BigDecimal addedAnnualDividends, BigDecimal addedMonthlyDividends, List<GoalImpact> goals,
                       String explanation, List<String> notes) {

    /**
     * @param price             one share in {@code priceCurrency}
     * @param priceInBase       one share in the base currency
     * @param weightAfterPercent the stock's share of the portfolio after the plan
     */
    record Buy(String symbol, String name, BigDecimal shares, BigDecimal price, String priceCurrency,
               BigDecimal priceInBase, BigDecimal cost, BigDecimal dividendYieldPercent,
               BigDecimal expectedMonthlyDividends, BigDecimal weightAfterPercent, String reason) {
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
