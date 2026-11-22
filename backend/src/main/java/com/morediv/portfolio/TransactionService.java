package com.morediv.portfolio;

import com.morediv.portfolio.LedgerCalculator.CashMovement;
import com.morediv.portfolio.LedgerCalculator.InsufficientQuantityException;
import com.morediv.portfolio.LedgerCalculator.Trade;
import com.morediv.shared.ApiErrors;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
class TransactionService {

    private final PortfolioService portfolios;
    private final HoldingRepository holdings;
    private final TransactionRepository transactions;

    TransactionService(PortfolioService portfolios, HoldingRepository holdings, TransactionRepository transactions) {
        this.portfolios = portfolios;
        this.holdings = holdings;
        this.transactions = transactions;
    }

    @Transactional(readOnly = true)
    List<TransactionResponse> list(long portfolioId) {
        portfolios.requireOwned(portfolioId);
        Map<Long, String> symbols = holdings.findByPortfolioIdOrderBySymbolAsc(portfolioId).stream()
                .collect(Collectors.toMap(Holding::getId, Holding::getSymbol));
        return transactions.findByPortfolioIdOrderByTradeDateDescIdDesc(portfolioId).stream()
                .map(t -> TransactionResponse.from(t, t.getHoldingId() == null ? null : symbols.get(t.getHoldingId())))
                .toList();
    }

    @Transactional(readOnly = true)
    List<CashBalanceResponse> cash(long portfolioId) {
        portfolios.requireOwned(portfolioId);
        var movements = transactions.findByPortfolioIdOrderByTradeDateDescIdDesc(portfolioId).stream()
                .map(t -> new CashMovement(t.getCurrency(), t.getAmount()))
                .toList();
        return LedgerCalculator.cashBalances(movements).entrySet().stream()
                .map(e -> new CashBalanceResponse(e.getKey(), e.getValue()))
                .toList();
    }

    TransactionResponse create(long portfolioId, TransactionRequest r) {
        var portfolio = portfolios.requireOwned(portfolioId);
        var transaction = r.type().isTrade() ? trade(portfolioId, r) : cashMovement(portfolio, r);
        var saved = transactions.saveAndFlush(transaction);
        String symbol = saved.getHoldingId() == null ? null
                : holdings.findById(saved.getHoldingId()).map(Holding::getSymbol).orElse(null);
        return TransactionResponse.from(saved, symbol);
    }

    void delete(long portfolioId, long transactionId) {
        portfolios.requireOwned(portfolioId);
        var transaction = transactions.findByIdAndPortfolioId(transactionId, portfolioId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Transaction " + transactionId + " not found"));

        if (transaction.getType().isTrade()) {
            var remaining = transactions.findByHoldingId(transaction.getHoldingId()).stream()
                    .filter(t -> !t.getId().equals(transactionId))
                    .map(PortfolioTransaction::toTrade)
                    .toList();
            try {
                LedgerCalculator.position(remaining);
            } catch (InsufficientQuantityException e) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Deleting this transaction would break a later sell. " + e.getMessage() + ".");
            }
        }
        transactions.delete(transaction);
    }

    private PortfolioTransaction trade(long portfolioId, TransactionRequest r) {
        var errors = new LinkedHashMap<String, String>();
        if (r.holdingId() == null) errors.put("holdingId", "is required for a " + r.type());
        if (r.quantity() == null) errors.put("quantity", "is required for a " + r.type());
        if (r.price() == null) errors.put("price", "is required for a " + r.type());
        throwIfAny(errors);

        var holding = holdings.findByIdAndPortfolioId(r.holdingId(), portfolioId)
                .orElseThrow(() -> ApiErrors.invalid("holdingId", "is not a holding of this portfolio"));
        if (r.currency() != null && !r.currency().equals(holding.getCurrency())) {
            throw ApiErrors.invalid("currency", "must be " + holding.getCurrency() + ", the currency of " + holding.getSymbol());
        }
        BigDecimal fee = r.fee() == null ? BigDecimal.ZERO : r.fee();
        BigDecimal price;
        try {
            price = PriceUnits.toHoldingCurrency(r.price(), r.priceCurrency(), holding.getCurrency());
        } catch (IllegalArgumentException e) {
            throw ApiErrors.invalid("priceCurrency", e.getMessage());
        }

        // Replay the holding's ledger with the new trade added; it goes last among same-day trades.
        var trades = new ArrayList<Trade>(transactions.findByHoldingId(holding.getId()).stream()
                .map(PortfolioTransaction::toTrade).toList());
        trades.add(new Trade(Long.MAX_VALUE, r.tradeDate(), r.type(), r.quantity(), price, fee));
        try {
            LedgerCalculator.position(trades);
        } catch (InsufficientQuantityException e) {
            throw ApiErrors.invalid("quantity", e.getMessage());
        }

        BigDecimal amount = LedgerCalculator.cashImpact(r.type(), r.quantity(), price, fee, null);
        // Store at the columns' scale so this response matches what a later GET reads back.
        return new PortfolioTransaction(portfolioId, holding.getId(), r.type(), r.tradeDate(),
                r.quantity().setScale(8, RoundingMode.HALF_EVEN), price.setScale(8, RoundingMode.HALF_EVEN),
                amount, LedgerCalculator.money(fee), holding.getCurrency(), fxRate(r), blankToNull(r.note()));
    }

    private PortfolioTransaction cashMovement(Portfolio portfolio, TransactionRequest r) {
        var errors = new LinkedHashMap<String, String>();
        if (r.amount() == null) errors.put("amount", "is required for a " + r.type());
        if (r.holdingId() != null) errors.put("holdingId", "must be empty for a " + r.type());
        throwIfAny(errors);

        String currency = r.currency() == null ? portfolio.getBaseCurrency() : r.currency();
        BigDecimal amount = LedgerCalculator.cashImpact(r.type(), null, null, null, r.amount());
        return new PortfolioTransaction(portfolio.getId(), null, r.type(), r.tradeDate(), null, null,
                amount, BigDecimal.ZERO, currency, fxRate(r), blankToNull(r.note()));
    }

    private static void throwIfAny(Map<String, String> errors) {
        if (!errors.isEmpty()) {
            throw ApiErrors.invalid(errors);
        }
    }

    private static BigDecimal fxRate(TransactionRequest r) {
        return r.fxRate() == null ? BigDecimal.ONE : r.fxRate();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
