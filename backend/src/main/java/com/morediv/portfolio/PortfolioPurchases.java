package com.morediv.portfolio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The public way for other features to record a purchase (carrying out a monthly buy plan). It goes through
 * the same checks as a BUY entered on the portfolio page; a stock the portfolio doesn't hold yet is added.
 */
@Service
@Transactional
public class PortfolioPurchases {

    private final PortfolioService portfolios;
    private final HoldingRepository holdings;
    private final TransactionRepository transactions;
    private final TransactionService transactionService;

    PortfolioPurchases(PortfolioService portfolios, HoldingRepository holdings, TransactionRepository transactions,
                       TransactionService transactionService) {
        this.portfolios = portfolios;
        this.holdings = holdings;
        this.transactions = transactions;
        this.transactionService = transactionService;
    }

    /**
     * @param name          used only when the stock is new to the portfolio
     * @param fund          a new holding is an ETF, else a stock
     * @param currency      the stock's trading currency (pounds for London), for a new holding
     * @param priceCurrency the unit {@code price} is in when it isn't the holding's currency: "GBX" for pence
     */
    public record Purchase(String symbol, String name, boolean fund, String currency, LocalDate tradeDate,
                           BigDecimal shares, BigDecimal price, String priceCurrency, String note) {
    }

    /**
     * @param price          one share as recorded, in {@code currency} (pence already turned into pounds)
     * @param holdingCreated the purchase added the stock to the portfolio
     */
    public record Bought(long transactionId, BigDecimal price, String currency, boolean holdingCreated) {
    }

    public Bought buy(long portfolioId, Purchase p) {
        portfolios.requireOwned(portfolioId);
        String symbol = p.symbol().strip().toUpperCase(Locale.ROOT);
        // Several rows can share a symbol on different exchanges: take the oldest.
        var existing = holdings.findByPortfolioIdOrderBySymbolAsc(portfolioId).stream()
                .filter(h -> h.getSymbol().equals(symbol))
                .min(Comparator.comparing(Holding::getId));
        var holding = existing.orElseGet(() -> holdings.saveAndFlush(new Holding(portfolioId, symbol, null, null,
                name(p.name()), p.currency().toUpperCase(Locale.ROOT), p.fund() ? AssetType.ETF : AssetType.STOCK)));
        var t = transactionService.create(portfolioId, new TransactionRequest(TransactionType.BUY, p.tradeDate(),
                holding.getId(), p.shares(), p.price(), null, null, null, null, p.note(), p.priceCurrency()));
        return new Bought(t.id(), t.price(), t.currency(), existing.isEmpty());
    }

    /**
     * Deletes a purchase made by {@link #buy}; nothing if it is already gone. 409 if a later sell needs its shares.
     *
     * @param removeHolding also remove the holding when the purchase added it and nothing else is left in it
     */
    public void undo(long portfolioId, long transactionId, boolean removeHolding) {
        portfolios.requireOwned(portfolioId);
        var t = transactions.findByIdAndPortfolioId(transactionId, portfolioId).orElse(null);
        if (t == null) {
            return;
        }
        long holdingId = t.getHoldingId();
        transactionService.delete(portfolioId, transactionId);
        if (removeHolding && transactions.findByHoldingId(holdingId).isEmpty()) {
            holdings.deleteById(holdingId);
        }
    }

    private static String name(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String n = name.strip();
        return n.length() > 200 ? n.substring(0, 200) : n;
    }
}
