package com.morediv.portfolio;

import com.morediv.marketdata.MarketDataProvider;
import com.morediv.marketdata.MarketDataUnavailableException;
import com.morediv.marketdata.UnknownSymbolException;
import com.morediv.portfolio.HoldingValuationResponse.Status;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * The public entry point of the portfolio feature for other features. Everything else here stays
 * package-private. Not @Transactional: like the valuation service, prices are fetched without holding
 * a DB connection.
 */
@Service
public class PortfolioSnapshots {

    private final PortfolioService portfolios;
    private final HoldingService holdings;
    private final HoldingValuationService valuations;
    private final MarginMetricsService metrics;
    private final MarketDataProvider marketData;

    PortfolioSnapshots(PortfolioService portfolios, HoldingService holdings, HoldingValuationService valuations,
                       MarginMetricsService metrics, MarketDataProvider marketData) {
        this.portfolios = portfolios;
        this.holdings = holdings;
        this.valuations = valuations;
        this.metrics = metrics;
        this.marketData = marketData;
    }

    /** A portfolio of the current user, without prices. */
    public record PortfolioRef(long id, String name, String baseCurrency) {
    }

    /** The current user's portfolios, sorted by name. */
    public List<PortfolioRef> list() {
        return portfolios.list().stream().map(p -> new PortfolioRef(p.id(), p.name(), p.baseCurrency())).toList();
    }

    /** 404 unless the portfolio exists and belongs to the current user. */
    public void requireOwned(long portfolioId) {
        portfolios.requireOwned(portfolioId);
    }

    public String baseCurrency(long portfolioId) {
        return portfolios.requireOwned(portfolioId).getBaseCurrency();
    }

    public String snapshotName(long portfolioId) {
        return portfolios.requireOwned(portfolioId).getName();
    }

    public PortfolioSnapshot snapshot(long portfolioId) {
        var portfolio = portfolios.requireOwned(portfolioId);
        String base = portfolio.getBaseCurrency();
        MarginMetricsResponse m = metrics.metrics(portfolioId);
        Map<Long, HoldingValuationResponse> valuationById = valuations.valuations(portfolioId).stream()
                .collect(Collectors.toMap(HoldingValuationResponse::holdingId, Function.identity()));
        Map<String, Optional<BigDecimal>> rates = new HashMap<>();

        List<PortfolioSnapshot.Position> positions = holdings.list(portfolioId).stream()
                .filter(h -> h.quantity().signum() > 0)
                .map(h -> {
                    var v = valuationById.get(h.id());
                    boolean ok = v != null && v.status() == Status.OK;
                    BigDecimal rate = rates.computeIfAbsent(h.currency(), c -> rate(c, base)).orElse(null);
                    BigDecimal valueInBase = ok && rate != null ? MarginCalculator.convert(v.marketValue(), rate) : null;
                    return new PortfolioSnapshot.Position(
                            h.symbol(), h.name(), h.assetType().name(), h.currency(), h.quantity(), h.costBasis(),
                            h.averageCost(),
                            ok ? v.price() : null,
                            ok ? v.marketValue() : null,
                            rate,
                            valueInBase,
                            valueInBase == null ? null : ValuationCalculator.weightPercent(valueInBase, m.portfolioValue()),
                            ok ? v.unrealizedGain() : null,
                            ok ? v.unrealizedGainPercent() : null,
                            ok ? v.dividendsReceived() : null,
                            v == null ? Status.UNAVAILABLE.name() : v.status().name());
                })
                .toList();

        return new PortfolioSnapshot(
                portfolioId, portfolio.getName(), base, portfolio.isMarginEnabled(),
                m.portfolioValue(), m.loan(), m.equity(), m.loanToValuePercent(), m.annualRate(), m.annualInterest(),
                m.cushions().stream()
                        .map(c -> new PortfolioSnapshot.Cushion(c.loanToValuePercent(), c.maxDropPercent()))
                        .toList(),
                positions,
                m.holdingsNotValued());
    }

    private Optional<BigDecimal> rate(String from, String to) {
        try {
            return Optional.of(marketData.exchangeRate(from, to));
        } catch (UnknownSymbolException | MarketDataUnavailableException e) {
            return Optional.empty();
        }
    }
}
