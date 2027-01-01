package com.morediv.advisor;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonTypeName;

/**
 * Inputs of the tools Claude may call. The SDK turns each record into a strict JSON schema; the name comes
 * from @JsonTypeName and the description from @JsonClassDescription (Jackson 2 annotations, read by the SDK).
 */
final class ToolInputs {

    private ToolInputs() {
    }

    /** get_portfolio takes no input; the SDK can't derive a schema without properties, so it is declared by hand. */
    static final String GET_PORTFOLIO = "get_portfolio";
    static final String GET_PORTFOLIO_DESCRIPTION = """
            The user's portfolio at live prices: every open holding (shares, cost, price, value, weight, gain,
            dividends received), totals in the base currency, margin loan, loan-to-value and how far prices can
            fall, estimated dividend income from the last 12 months' dividends, and progress towards each
            monthly income goal that applies (for goals of all portfolios: this portfolio's share only). Call it whenever the answer depends on the portfolio.""";

    @JsonTypeName("get_stock_info")
    @JsonClassDescription("""
            Live price and dividend facts for one stock or ETF: name, exchange, price, dividend per share over
            the last 12 months, dividend yield, and dividends per share for each of the last 5 calendar years
            with the change against the previous year. London prices are converted from pence to pounds.""")
    record GetStockInfo(
            @JsonPropertyDescription("Yahoo Finance symbol with exchange suffix, e.g. KO, ASML.AS, HSBA.L, ULVR.L")
            String symbol) {
    }

    @JsonTypeName("search_stocks")
    @JsonClassDescription("Find Yahoo Finance symbols by company name, ticker or ISIN. Returns up to 8 matches.")
    record SearchStocks(
            @JsonPropertyDescription("Company name, ticker or ISIN, e.g. \"Unilever\" or \"NL0010273215\"")
            String query) {
    }

    @JsonTypeName("simulate_purchase")
    @JsonClassDescription("""
            What buying a stock for an amount would do: whole shares bought, cost, money left, expected yearly
            dividends, the stock's weight afterwards, and (when paid with the margin loan) the new loan,
            loan-to-value and yearly interest. Compares the result with the user's maximum loan-to-value.
            Fees are not included.""")
    record SimulatePurchase(
            @JsonPropertyDescription("Yahoo Finance symbol, e.g. KO")
            String symbol,
            @JsonPropertyDescription("Amount to invest in the portfolio's base currency, as a decimal string, e.g. \"500\"")
            String amount,
            @JsonPropertyDescription("true to pay with the margin loan (borrowing), false to pay with cash")
            boolean fundedWithLoan) {
    }

    // ---- Overall chat (all portfolios) ----

    static final String GET_ALL_PORTFOLIOS = "get_all_portfolios";
    static final String GET_ALL_PORTFOLIOS_DESCRIPTION = """
            All of the user's portfolios at live prices: for each portfolio the same report as get_portfolio
            (holdings, totals, loan, loan-to-value, dividend income, progress of that portfolio's own
            goals), plus combined totals of all portfolios in one currency (value, loan, net value,
            loan-to-value, dividend income, yield), progress of the goals for all portfolios against the combined
            income, and exposure per stock and per currency across portfolios
            (the same stock in two portfolios is added up). Call it whenever the answer depends on the portfolios.""";

    @JsonTypeName("simulate_purchase")
    @JsonClassDescription("""
            What buying a stock for an amount in one of the portfolios would do: whole shares bought, cost, money
            left, expected yearly dividends, the stock's weight in that portfolio afterwards, and (when paid with
            that portfolio's margin loan) the new loan, loan-to-value and yearly interest, compared with the
            user's maximum loan-to-value. Fees are not included.""")
    record SimulatePurchaseInPortfolio(
            @JsonPropertyDescription("Id of the portfolio to buy in, from get_all_portfolios (portfolio.portfolioId)")
            long portfolioId,
            @JsonPropertyDescription("Yahoo Finance symbol, e.g. KO")
            String symbol,
            @JsonPropertyDescription("Amount to invest in that portfolio's base currency, as a decimal string, e.g. \"500\"")
            String amount,
            @JsonPropertyDescription("true to pay with that portfolio's margin loan (borrowing), false to pay with cash")
            boolean fundedWithLoan) {
    }

    // ---- Buy plan ----

    static final String SUBMIT_BUY_PLAN = "submit_buy_plan";

    @JsonTypeName(SUBMIT_BUY_PLAN)
    @JsonClassDescription("""
            Hand in the finished buy plan. The app checks it: it buys whole shares for each amount at the live
            price, pays with the new cash first and the loan for the rest, and rejects a plan above the budget
            or with an amount below one share, telling you why so you can fix it and call this tool again.
            The app shows the shares, costs, loan, loan-to-value and dividend figures itself; your text only
            explains the choices.""")
    record SubmitBuyPlan(
            @JsonPropertyDescription("The stocks to buy, 1 to " + MAX_BUYS + ", each symbol once")
            java.util.List<PlannedBuy> buys,
            @JsonPropertyDescription("""
                    Why this plan, in Markdown, in the user's language: which goals it serves, why these stocks
                    in this portfolio now (diversification, income, recent news with dates), how much of the loan
                    room is used and why, and the main risks. No figures that are not from a tool result.""")
            String explanation,
            @JsonPropertyDescription("""
                    Only when the user challenges a plan: "agree" when you hand in the user's version (the app may
                    still cut it to the limits), "disagree" when you hand in a different plan. Leave it out otherwise.""")
            String verdict) {

        SubmitBuyPlan(java.util.List<PlannedBuy> buys, String explanation) {
            this(buys, explanation, null);
        }
    }

    static final int MAX_BUYS = 5;

    record PlannedBuy(
            @JsonPropertyDescription("Yahoo Finance symbol, e.g. KO or ALV.DE")
            String symbol,
            @JsonPropertyDescription("Amount to spend on it in the portfolio's base currency, as a decimal string, e.g. \"1500\"")
            String amount,
            @JsonPropertyDescription("One or two sentences: why this stock, for which goal")
            String reason) {
    }
}
