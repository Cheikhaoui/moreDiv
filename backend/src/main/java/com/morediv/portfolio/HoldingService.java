package com.morediv.portfolio;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;

import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
class HoldingService {

    private final PortfolioService portfolios;
    private final HoldingRepository holdings;
    private final TransactionRepository transactions;
    private final TransactionService transactionService;

    HoldingService(PortfolioService portfolios, HoldingRepository holdings, TransactionRepository transactions,
                   TransactionService transactionService) {
        this.portfolios = portfolios;
        this.holdings = holdings;
        this.transactions = transactions;
        this.transactionService = transactionService;
    }

    /** All holdings, including closed ones (quantity 0), each with its position replayed from the ledger. */
    @Transactional(readOnly = true)
    List<HoldingResponse> list(long portfolioId) {
        portfolios.requireOwned(portfolioId);
        var tradesByHolding = transactions.findByPortfolioIdOrderByTradeDateDescIdDesc(portfolioId).stream()
                .filter(t -> t.getType().isTrade())
                .collect(groupingBy(PortfolioTransaction::getHoldingId, mapping(PortfolioTransaction::toTrade, toList())));

        return holdings.findByPortfolioIdOrderBySymbolAsc(portfolioId).stream()
                .map(h -> HoldingResponse.from(h, LedgerCalculator.position(tradesByHolding.getOrDefault(h.getId(), List.of()))))
                .toList();
    }

    /** Each holding's buys and sells, for calculations that replay them (e.g. dividends). */
    @Transactional(readOnly = true)
    Map<Long, List<LedgerCalculator.Trade>> tradesByHolding(long portfolioId) {
        portfolios.requireOwned(portfolioId);
        return transactions.findByPortfolioIdOrderByTradeDateDescIdDesc(portfolioId).stream()
                .filter(t -> t.getType().isTrade())
                .collect(groupingBy(PortfolioTransaction::getHoldingId, mapping(PortfolioTransaction::toTrade, toList())));
    }

    HoldingResponse create(long portfolioId, HoldingRequest request) {
        portfolios.requireOwned(portfolioId);
        String symbol = request.symbol().strip().toUpperCase(Locale.ROOT);
        String exchange = upperOrNull(request.exchange());
        if (holdings.existsSymbol(portfolioId, symbol, exchange)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This portfolio already has " + symbol + (exchange == null ? "" : " on " + exchange));
        }
        var holding = holdings.saveAndFlush(new Holding(portfolioId, symbol, exchange, upperOrNull(request.isin()),
                blankToNull(request.name()), request.currency(),
                request.assetType() == null ? AssetType.STOCK : request.assetType()));
        var buy = request.initialBuy();
        if (buy != null) {
            // Same @Transactional method: if the buy fails, the holding is rolled back too.
            transactionService.create(portfolioId, new TransactionRequest(TransactionType.BUY, buy.tradeDate(),
                    holding.getId(), buy.quantity(), buy.price(), buy.fee(), null, null, null, null, buy.priceCurrency()));
        }
        var trades = transactions.findByHoldingId(holding.getId()).stream().map(PortfolioTransaction::toTrade).toList();
        return HoldingResponse.from(holding, LedgerCalculator.position(trades));
    }

    HoldingResponse update(long portfolioId, long holdingId, HoldingUpdateRequest request) {
        portfolios.requireOwned(portfolioId);
        var holding = require(portfolioId, holdingId);
        String symbol = request.symbol().strip().toUpperCase(Locale.ROOT);
        String exchange = upperOrNull(request.exchange());
        boolean renamed = !symbol.equals(holding.getSymbol()) || !Objects.equals(exchange, holding.getExchange());
        if (renamed && holdings.existsSymbol(portfolioId, symbol, exchange)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This portfolio already has " + symbol + (exchange == null ? "" : " on " + exchange));
        }
        if (!request.currency().equals(holding.getCurrency())) {
            transactions.relabelCurrency(holdingId, request.currency());
            holding = require(portfolioId, holdingId); // the bulk update cleared the persistence context
        }
        holding.update(symbol, exchange, upperOrNull(request.isin()), blankToNull(request.name()), request.currency(),
                request.assetType() == null ? holding.getAssetType() : request.assetType());
        holdings.saveAndFlush(holding);
        var trades = transactions.findByHoldingId(holdingId).stream().map(PortfolioTransaction::toTrade).toList();
        return HoldingResponse.from(holding, LedgerCalculator.position(trades));
    }

    /** Also deletes the holding's transactions (ON DELETE CASCADE). */
    void delete(long portfolioId, long holdingId) {
        portfolios.requireOwned(portfolioId);
        holdings.delete(require(portfolioId, holdingId));
    }

    @Transactional(readOnly = true)
    Holding require(long portfolioId, long holdingId) {
        return holdings.findByIdAndPortfolioId(holdingId, portfolioId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Holding " + holdingId + " not found"));
    }

    private static String upperOrNull(String s) {
        String v = blankToNull(s);
        return v == null ? null : v.toUpperCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
