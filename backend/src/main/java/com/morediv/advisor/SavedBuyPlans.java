package com.morediv.advisor;

import com.morediv.auth.CurrentUser;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The plan the user keeps for each month: one per month, saved again = replaced. */
@Service
class SavedBuyPlans {

    private static final TypeReference<List<SaveBuyPlanRequest.Entry>> DISCUSSION = new TypeReference<>() {
    };

    private final SavedBuyPlanRepository plans;
    private final BuyPlanService buyPlans;
    private final CurrentUser currentUser;
    private final JsonMapper json;
    private final TransactionTemplate tx;

    SavedBuyPlans(SavedBuyPlanRepository plans, BuyPlanService buyPlans, CurrentUser currentUser, JsonMapper json,
                  TransactionTemplate tx) {
        this.plans = plans;
        this.buyPlans = buyPlans;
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
            saved.replace(r.plan().request().portfolioId(), json.writeValueAsString(plan), json.writeValueAsString(discussion));
            return response(plans.saveAndFlush(saved));
        });
    }

    List<SavedBuyPlanResponse.Summary> list() {
        return plans.findByUserIdOrderByMonthDesc(currentUser.id()).stream().map(saved -> {
            var plan = plan(saved);
            return new SavedBuyPlanResponse.Summary(month(saved), plan.budget().portfolioName(), plan.budget().baseCurrency(),
                    plan.totalCost(), plan.buys().size(), saved.getUpdatedAt());
        }).toList();
    }

    /** @param month e.g. "2027-01"; 404 if nothing was kept for it */
    SavedBuyPlanResponse get(String month) {
        return plans.findByUserIdAndMonth(currentUser.id(), parse(month)).map(this::response)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No plan saved for " + month));
    }

    void delete(String month) {
        tx.executeWithoutResult(status -> plans.findByUserIdAndMonth(currentUser.id(), parse(month))
                .ifPresent(plans::delete));
    }

    private SavedBuyPlanResponse response(SavedBuyPlan saved) {
        return new SavedBuyPlanResponse(month(saved), saved.getUpdatedAt(), plan(saved),
                json.readValue(saved.getDiscussion(), DISCUSSION));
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
