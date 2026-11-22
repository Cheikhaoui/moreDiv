package com.morediv.portfolio;

import com.morediv.marketdata.DividendEvent;
import com.morediv.marketdata.MarketDataProvider;
import com.morediv.marketdata.MarketDataUnavailableException;
import com.morediv.marketdata.Quote;
import com.morediv.marketdata.UnknownSymbolException;
import com.morediv.portfolio.HoldingValuationResponse.Status;
import com.morediv.portfolio.LedgerCalculator.Trade;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import org.springframework.stereotype.Service;

/**
 * Values open holdings at the current market price. Deliberately not @Transactional: positions are read
 * first (short DB transaction inside HoldingService), then prices are fetched without holding a DB connection.
 */
@Service
class HoldingValuationService {

    private final HoldingService holdings;
    private final MarketDataProvider marketData;

    HoldingValuationService(HoldingService holdings, MarketDataProvider marketData) {
        this.holdings = holdings;
        this.marketData = marketData;
    }

    List<HoldingValuationResponse> valuations(long portfolioId) {
        var open = holdings.list(portfolioId).stream()
                .filter(h -> h.quantity().signum() > 0)
                .toList();
        var trades = holdings.tradesByHolding(portfolioId);
        LocalDate today = LocalDate.now();

        // One virtual thread per holding: the quote calls wait on the network in parallel, so a portfolio
        // of 20 holdings takes about as long as its slowest quote, not the sum of all of them.
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var futures = open.stream()
                    .map(h -> CompletableFuture.supplyAsync(() -> value(h, trades.getOrDefault(h.id(), List.of()), today), executor))
                    .toList();
            return futures.stream().map(CompletableFuture::join).toList();
        }
    }

    private HoldingValuationResponse value(HoldingResponse h, List<Trade> trades, LocalDate today) {
        Quote quote;
        try {
            quote = marketData.quote(h.symbol());
        } catch (UnknownSymbolException e) {
            return HoldingValuationResponse.failed(h.id(), h.currency(), Status.UNKNOWN_SYMBOL,
                    "No price found for " + h.symbol() + ". Check the symbol.");
        } catch (MarketDataUnavailableException e) {
            return HoldingValuationResponse.failed(h.id(), h.currency(), Status.UNAVAILABLE, "Price temporarily unavailable.");
        }

        BigDecimal price = quote.price();
        String currency = quote.currency();
        if ("GBp".equals(currency)) { // London listings quote in pence
            price = price.movePointLeft(2);
            currency = "GBP";
        }
        if (currency == null || !currency.equalsIgnoreCase(h.currency())) {
            return HoldingValuationResponse.failed(h.id(), h.currency(), Status.CURRENCY_MISMATCH,
                    "%s is priced in %s but the holding is in %s. Check the symbol (e.g. ASML.AS for Amsterdam)."
                            .formatted(h.symbol(), currency, h.currency()));
        }
        return HoldingValuationResponse.ok(h.id(), h.currency(), price, quote.marketTime(),
                ValuationCalculator.value(h.quantity(), h.costBasis(), price), h.costBasis(),
                dividends(h, trades, today));
    }

    /** Gross dividends since the first buy; null if the history can't be loaded or is in another currency. */
    private DividendCalculator.Received dividends(HoldingResponse h, List<Trade> trades, LocalDate today) {
        var firstBuy = trades.stream().map(Trade::date).min(LocalDate::compareTo);
        if (firstBuy.isEmpty()) {
            return DividendCalculator.received(trades, List.of(), today);
        }
        List<DividendEvent> events;
        try {
            events = marketData.dividends(h.symbol(), firstBuy.get());
        } catch (UnknownSymbolException | MarketDataUnavailableException e) {
            return null;
        }
        var perShare = new ArrayList<DividendCalculator.PerShare>();
        for (var e : events) {
            BigDecimal amount = e.amount();
            String currency = e.currency();
            if ("GBp".equals(currency)) { // London dividends are in pence, like London prices
                amount = amount.movePointLeft(2);
                currency = "GBP";
            }
            if (currency == null || !currency.equalsIgnoreCase(h.currency())) {
                return null;
            }
            perShare.add(new DividendCalculator.PerShare(e.exDate(), amount));
        }
        return DividendCalculator.received(trades, perShare, today);
    }
}
