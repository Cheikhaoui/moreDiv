package com.morediv.advisor;

import java.math.BigDecimal;
import java.util.List;

/**
 * How much a buy plan can spend, computed in Java before any AI call. Money in the portfolio's base currency.
 *
 * @param targetLoanToValuePercent         the target used; null when there is none (no maximum in the profile)
 * @param loanRoom                         the most that can be borrowed this month; 0 without margin
 * @param budget                           cash + loanRoom
 * @param loanToValueAtFullBudgetPercent   the loan-to-value if the whole budget is spent
 */
record BuyPlanBudget(long portfolioId, String portfolioName, String baseCurrency, boolean marginEnabled,
                     BigDecimal cash, boolean useMargin, BigDecimal maxLoanToValuePercent,
                     BigDecimal targetLoanToValuePercent, BigDecimal holdingsValue, BigDecimal loan,
                     BigDecimal loanToValuePercent, BigDecimal loanAnnualRatePercent, BigDecimal loanRoom,
                     BigDecimal budget, BigDecimal loanToValueAtFullBudgetPercent, List<String> notes) {
}
