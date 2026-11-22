package com.morediv.portfolio;

import com.morediv.marketdata.MarketDataProvider;
import com.morediv.marketdata.MarketDataUnavailableException;
import com.morediv.marketdata.UnknownSymbolException;
import com.morediv.portfolio.HoldingValuationResponse.Status;
import com.morediv.portfolio.MarginMetricsResponse.Cushion;
import com.morediv.portfolio.MarginMetricsResponse.ExchangeRate;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Loan-to-value, interest and drawdown cushion. Like HoldingValuationService not @Transactional:
 * DB reads happen in the called services, prices and rates are fetched without holding a connection.
 */
@Service
class MarginMetricsService {

    /** Loan-to-value levels to show a cushion for. */
    static final List<BigDecimal> LIMITS = List.of(new BigDecimal("30"), new BigDecimal("40"), new BigDecimal("50"));

    private final PortfolioService portfolios;
    private final MarginService margins;
    private final HoldingValuationService valuations;
    private final MarketDataProvider marketData;

    MarginMetricsService(PortfolioService portfolios, MarginService margins, HoldingValuationService valuations,
                         MarketDataProvider marketData) {
        this.portfolios = portfolios;
        this.margins = margins;
        this.valuations = valuations;
        this.marketData = marketData;
    }

    MarginMetricsResponse metrics(long portfolioId) {
        String base = portfolios.requireOwned(portfolioId).getBaseCurrency();
        var current = Optional.ofNullable(margins.overview(portfolioId).current());
        var rates = new Rates(base);

        BigDecimal value = BigDecimal.ZERO;
        int valued = 0;
        int notValued = 0;
        for (var v : valuations.valuations(portfolioId)) {
            BigDecimal rate = v.status() == Status.OK ? rates.get(v.currency()) : null;
            if (rate == null) {
                notValued++;
            } else {
                value = value.add(MarginCalculator.convert(v.marketValue(), rate));
                valued++;
            }
        }

        // Not Optional.map: it would turn "no rate" (null) into "no loan" and hide the risk.
        BigDecimal loan = BigDecimal.ZERO;
        if (current.isPresent()) {
            BigDecimal rate = rates.get(current.get().currency());
            loan = rate == null ? null : MarginCalculator.convert(current.get().amount(), rate);
        }
        BigDecimal annualRate = current.map(MarginLoanResponse::annualRate).orElse(null);

        if (loan == null) {
            return new MarginMetricsResponse(base, value, null, null, null, annualRate, null, List.of(),
                    rates.used(), valued, notValued);
        }
        BigDecimal portfolioValue = value;
        BigDecimal loanInBase = loan;
        var cushions = LIMITS.stream()
                .map(limit -> new Cushion(limit, MarginCalculator.maxDropPercent(loanInBase, portfolioValue, limit)))
                .filter(c -> c.maxDropPercent() != null)
                .toList();
        return new MarginMetricsResponse(
                base,
                value,
                loan,
                LedgerCalculator.money(value.subtract(loan)),
                MarginCalculator.loanToValuePercent(loan, value),
                annualRate,
                annualRate == null ? null : MarginCalculator.estimatedAnnualInterest(loan, annualRate),
                cushions,
                rates.used(),
                valued,
                notValued);
    }

    /** Fetches each currency's rate to base once per request; null when no rate is available. */
    private final class Rates {
        private final String base;
        private final Map<String, Optional<BigDecimal>> byCurrency = new LinkedHashMap<>();

        Rates(String base) {
            this.base = base;
        }

        BigDecimal get(String currency) {
            return byCurrency.computeIfAbsent(currency, c -> {
                try {
                    return Optional.of(marketData.exchangeRate(c, base));
                } catch (UnknownSymbolException | MarketDataUnavailableException e) {
                    return Optional.empty();
                }
            }).orElse(null);
        }

        List<ExchangeRate> used() {
            return byCurrency.entrySet().stream()
                    .filter(e -> e.getValue().isPresent() && !e.getKey().equals(base))
                    .map(e -> new ExchangeRate(e.getKey(), base, e.getValue().get()))
                    .toList();
        }
    }
}
