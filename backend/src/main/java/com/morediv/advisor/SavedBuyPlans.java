package com.morediv.advisor;

import com.morediv.advisor.SavedBuyPlanResponse.Execution;
import com.morediv.advisor.SavedBuyPlanResponse.StepStatus;
import com.morediv.auth.CurrentUser;
import com.morediv.portfolio.PortfolioPurchases;
import com.morediv.shared.ApiErrors;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The plan the user keeps for each month: one per month, saved again = replaced. The user then buys it stock by
 * stock (each a BUY in the portfolio) or skips stocks; once something is bought or skipped the plan can no longer
 * be replaced, and once every stock is done it is closed.
 */
@Service
class SavedBuyPlans {

    private static final TypeReference<List<SaveBuyPlanRequest.Entry>> DISCUSSION = new TypeReference<>() {
    };

    private final SavedBuyPlanRepository plans;
    private final PlanStepRepository steps;
    private final BuyPlanService buyPlans;
    private final PortfolioPurchases purchases;
    private final CurrentUser currentUser;
    private final JsonMapper json;
    private final TransactionTemplate tx;

    SavedBuyPlans(SavedBuyPlanRepository plans, PlanStepRepository steps, BuyPlanService buyPlans,
                  PortfolioPurchases purchases, CurrentUser currentUser, JsonMapper json, TransactionTemplate tx) {
        this.plans = plans;
        this.steps = steps;
        this.buyPlans = buyPlans;
        this.purchases = purchases;
        this.currentUser = currentUser;
        this.json = json;
        this.tx = tx;
    }

    /** Prices the plan at live prices (outside the transaction: it calls the market data provider), then keeps it. */
    SavedBuyPlanResponse saveForThisMonth(SaveBuyPlanRequest r) {
        var plan = buyPlans.evaluate(r.plan(), blankToNull(r.model()), r.verdict());
        var discussion = r.discussion() == null ? List.<SaveBuyPlanRequest.Entry>of() : r.discussion();
        long userId = currentUser.id();
        LocalDate month = YearMonth.now().atDay(1);
        return tx.execute(status -> {
            var saved = plans.findByUserIdAndMonth(userId, month).orElseGet(() -> new SavedBuyPlan(userId, month));
            if (saved.getId() != null && steps.existsByPlanId(saved.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "You have started buying this month's plan,"
                        + " so it can't be replaced. Undo its bought and skipped stocks first.");
            }
            saved.replace(r.plan().request().portfolioId(), json.writeValueAsString(plan), json.writeValueAsString(discussion));
            return response(plans.saveAndFlush(saved));
        });
    }

    List<SavedBuyPlanResponse.Summary> list() {
        return plans.findByUserIdOrderByMonthDesc(currentUser.id()).stream().map(saved -> {
            var plan = plan(saved);
            return new SavedBuyPlanResponse.Summary(month(saved), plan.budget().portfolioName(), plan.budget().baseCurrency(),
                    plan.totalCost(), plan.buys().size(), execution(plan, steps.findByPlanIdOrderById(saved.getId())),
                    saved.getUpdatedAt());
        }).toList();
    }

    /** @param month e.g. "2027-01"; 404 if nothing was kept for it */
    SavedBuyPlanResponse get(String month) {
        return response(require(month));
    }

    /** Deletes the plan only: what was bought stays in the portfolio. */
    void delete(String month) {
        tx.executeWithoutResult(status -> plans.findByUserIdAndMonth(currentUser.id(), parse(month))
                .ifPresent(plans::delete));
    }

    /**
     * Records the stocks the user bought (a BUY each, at the shares, price and date they really got) or skipped.
     * All or nothing: if one buy is refused, none is kept.
     */
    SavedBuyPlanResponse execute(String month, ExecutePlanRequest r) {
        return tx.execute(status -> {
            var saved = require(month);
            Long portfolioId = saved.getPortfolioId();
            if (portfolioId == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The portfolio of this plan was deleted.");
            }
            var plan = plan(saved);
            Map<String, BuyPlanResponse.Buy> buys = plan.buys().stream()
                    .collect(Collectors.toMap(BuyPlanResponse.Buy::symbol, Function.identity()));
            var done = steps.findByPlanIdOrderById(saved.getId()).stream().map(PlanStep::getSymbol)
                    .collect(Collectors.toCollection(HashSet::new));
            String note = "Monthly plan · " + YearMonth.from(saved.getMonth()).format(
                    java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));

            for (int i = 0; i < r.steps().size(); i++) {
                var step = r.steps().get(i);
                String field = "steps[" + i + "]";
                String symbol = step.symbol().strip().toUpperCase(Locale.ROOT);
                var buy = buys.get(symbol);
                if (buy == null) {
                    throw ApiErrors.invalid(field + ".symbol", symbol + " is not in this plan");
                }
                if (!done.add(symbol)) {
                    throw ApiErrors.invalid(field + ".symbol", symbol + " is already bought or skipped");
                }
                if (step.action() == ExecutePlanRequest.Action.SKIP) {
                    steps.save(PlanStep.skipped(saved.getId(), symbol));
                    continue;
                }
                var missing = new LinkedHashMap<String, String>();
                if (step.tradeDate() == null) missing.put(field + ".tradeDate", "is required to buy " + symbol);
                if (step.shares() == null) missing.put(field + ".shares", "is required to buy " + symbol);
                if (step.price() == null) missing.put(field + ".price", "is required to buy " + symbol);
                if (!missing.isEmpty()) {
                    throw ApiErrors.invalid(missing);
                }
                PortfolioPurchases.Bought bought;
                try {
                    bought = purchases.buy(portfolioId, new PortfolioPurchases.Purchase(symbol, buy.name(), buy.fund(),
                            buy.priceCurrency(), step.tradeDate(), step.shares(), step.price(),
                            blankToNull(step.priceCurrency()), note));
                } catch (ErrorResponseException e) {
                    // The portfolio's own checks (e.g. a price in the wrong currency), shown on the stock's line.
                    throw ApiErrors.invalid(field, symbol + ": " + e.getBody().getDetail());
                }
                steps.save(PlanStep.bought(saved.getId(), symbol, step.tradeDate(),
                        step.shares().setScale(8, RoundingMode.HALF_EVEN), bought.price(), bought.currency(),
                        bought.transactionId(), bought.holdingCreated()));
            }
            steps.flush();
            return response(saved);
        });
    }

    /**
     * Puts a stock back to do: a skip is forgotten; a buy is deleted from the portfolio (with the holding, if the
     * buy added it and nothing else is in it). 409 if a later sell needs the shares.
     */
    SavedBuyPlanResponse undo(String month, String symbol) {
        return tx.execute(status -> {
            var saved = require(month);
            var step = steps.findByPlanIdAndSymbol(saved.getId(), symbol.strip().toUpperCase(Locale.ROOT))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            symbol + " is not bought or skipped in this plan"));
            // The step first: deleting its BUY would also delete it (ON DELETE CASCADE) behind Hibernate's back.
            steps.delete(step);
            steps.flush();
            if (step.getStatus() == PlanStep.Status.BOUGHT && saved.getPortfolioId() != null) {
                purchases.undo(saved.getPortfolioId(), step.getTransactionId(), step.isHoldingCreated());
            }
            return response(saved);
        });
    }

    private SavedBuyPlan require(String month) {
        return plans.findByUserIdAndMonth(currentUser.id(), parse(month))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No plan saved for " + month));
    }

    private SavedBuyPlanResponse response(SavedBuyPlan saved) {
        var plan = plan(saved);
        var done = steps.findByPlanIdOrderById(saved.getId());
        Map<String, PlanStep> bySymbol = done.stream().collect(Collectors.toMap(PlanStep::getSymbol, Function.identity()));
        var lines = plan.buys().stream().map(b -> step(b.symbol(), bySymbol.get(b.symbol()))).toList();
        return new SavedBuyPlanResponse(month(saved), saved.getUpdatedAt(), saved.getPortfolioId(),
                execution(plan, done), lines, plan, json.readValue(saved.getDiscussion(), DISCUSSION));
    }

    private static SavedBuyPlanResponse.Step step(String symbol, PlanStep s) {
        if (s == null) {
            return new SavedBuyPlanResponse.Step(symbol, StepStatus.TO_DO, null, null, null, null, null);
        }
        if (s.getStatus() == PlanStep.Status.SKIPPED) {
            return new SavedBuyPlanResponse.Step(symbol, StepStatus.SKIPPED, null, null, null, null, null);
        }
        BigDecimal cost = s.getShares().multiply(s.getPrice()).setScale(2, RoundingMode.HALF_EVEN);
        return new SavedBuyPlanResponse.Step(symbol, StepStatus.BOUGHT, s.getTradeDate(), s.getShares(), s.getPrice(),
                s.getCurrency(), cost);
    }

    private static Execution execution(BuyPlanResponse plan, List<PlanStep> done) {
        if (done.isEmpty()) {
            return Execution.NOT_STARTED;
        }
        var symbols = done.stream().map(PlanStep::getSymbol).collect(Collectors.toSet());
        return plan.buys().stream().allMatch(b -> symbols.contains(b.symbol())) ? Execution.DONE : Execution.IN_PROGRESS;
    }

    private BuyPlanResponse plan(SavedBuyPlan saved) {
        return json.readValue(saved.getPlan(), BuyPlanResponse.class);
    }

    private static String month(SavedBuyPlan saved) {
        return YearMonth.from(saved.getMonth()).toString();
    }

    private static LocalDate parse(String month) {
        try {
            return YearMonth.parse(month).atDay(1);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The month must look like 2027-01.", e);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
