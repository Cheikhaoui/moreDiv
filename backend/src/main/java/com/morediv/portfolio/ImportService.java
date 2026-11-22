package com.morediv.portfolio;

import com.morediv.marketdata.InstrumentMatch;
import com.morediv.marketdata.MarketDataProvider;
import com.morediv.marketdata.MarketDataUnavailableException;
import com.morediv.shared.ApiErrors;
import com.morediv.statement.StatementDocument;
import com.morediv.statement.StatementReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Import trades from a document in two steps: {@link #preview} reads and checks (saves nothing),
 * {@link #commit} saves the rows the user confirmed. All amounts go through the normal ledger code,
 * so the same rules apply as for trades entered by hand (e.g. no selling more than you hold).
 */
@Service
class ImportService {

    private final PortfolioService portfolios;
    private final HoldingService holdingService;
    private final HoldingRepository holdings;
    private final TransactionRepository transactions;
    private final TransactionService transactionService;
    private final StatementReader reader;
    private final MarketDataProvider marketData;

    ImportService(PortfolioService portfolios, HoldingService holdingService, HoldingRepository holdings,
                  TransactionRepository transactions, TransactionService transactionService,
                  StatementReader reader, MarketDataProvider marketData) {
        this.portfolios = portfolios;
        this.holdingService = holdingService;
        this.holdings = holdings;
        this.transactions = transactions;
        this.transactionService = transactionService;
        this.reader = reader;
        this.marketData = marketData;
    }

    /** Not @Transactional: reading the document can take a minute and must not hold a DB connection. */
    ImportPreviewResponse preview(long portfolioId, StatementDocument document) {
        portfolios.requireOwned(portfolioId);
        var extraction = reader.read(document);

        List<Holding> existing = holdings.findByPortfolioIdOrderBySymbolAsc(portfolioId);
        Map<Long, List<PortfolioTransaction>> tradesByHolding = new HashMap<>();
        for (var t : transactions.findByPortfolioIdOrderByTradeDateDescIdDesc(portfolioId)) {
            if (t.getHoldingId() != null) {
                tradesByHolding.computeIfAbsent(t.getHoldingId(), k -> new ArrayList<>()).add(t);
            }
        }
        var searches = new HashMap<String, Optional<InstrumentMatch>>();
        LocalDate today = LocalDate.now();

        var rows = new ArrayList<ImportPreviewResponse.Row>();
        for (int i = 0; i < extraction.trades().size(); i++) {
            var extracted = extraction.trades().get(i);
            var p = ImportRowParser.parse(extracted, today);
            var warnings = new ArrayList<>(p.warnings());

            Long holdingId = null;
            String symbol = p.symbol();
            String name = p.name();
            String currency = p.currency();
            var match = matchHolding(existing, p);
            if (match.isPresent()) {
                var h = match.get();
                holdingId = h.getId();
                symbol = h.getSymbol();
                name = h.getName() != null ? h.getName() : name;
                if (currency != null && !currency.equals(h.getCurrency())) {
                    warnings.add(h.getSymbol() + " is held in " + h.getCurrency() + " but this trade is in " + currency + ".");
                }
                currency = h.getCurrency();
            } else {
                var suggestion = suggest(p, searches);
                if (suggestion.isPresent()) {
                    if (!suggestion.get().symbol().equalsIgnoreCase(Objects.requireNonNullElse(symbol, ""))) {
                        warnings.add("New holding: symbol " + suggestion.get().symbol() + " suggested from "
                                + Objects.requireNonNullElse(symbol, name) + ". Please check it.");
                    } else {
                        warnings.add("New holding: it will be created.");
                    }
                    symbol = suggestion.get().symbol();
                    name = name != null ? name : suggestion.get().name();
                } else {
                    warnings.add("New holding: no matching symbol found. Enter the symbol yourself.");
                }
            }

            boolean duplicate = holdingId != null && isDuplicate(tradesByHolding.getOrDefault(holdingId, List.of()), p, currency);
            rows.add(new ImportPreviewResponse.Row(i, p.tradeDate(), p.type(), holdingId, symbol, name, p.isin(), currency,
                    p.quantity(), p.price(), p.priceCurrency(), p.fee(), duplicate, List.copyOf(warnings),
                    extracted.sourceText()));
        }
        return new ImportPreviewResponse(document.filename(), rows, extraction.notes());
    }

    /**
     * Saves all rows in one database transaction: if one row is rejected, nothing is saved. Rows are
     * applied by date (buys before sells on the same day), so a sell finds the shares bought earlier.
     */
    @Transactional
    ImportResponse commit(long portfolioId, ImportRequest request) {
        portfolios.requireOwned(portfolioId);
        var rows = request.rows();
        var order = IntStream.range(0, rows.size()).boxed()
                .sorted(Comparator.<Integer, LocalDate>comparing(i -> rows.get(i).tradeDate())
                        .thenComparing(i -> rows.get(i).type() == TransactionType.SELL ? 1 : 0))
                .toList();

        int created = 0;
        for (int i : order) {
            var row = rows.get(i);
            try {
                if (!row.type().isTrade()) {
                    throw ApiErrors.invalid("type", "must be BUY or SELL");
                }
                Long holdingId = row.holdingId();
                if (holdingId == null) {
                    var found = findBySymbol(portfolioId, row.symbol(), row.currency());
                    if (found.isPresent()) {
                        holdingId = found.get().getId();
                    } else {
                        holdingId = holdingService.create(portfolioId, new HoldingRequest(row.symbol(), null,
                                row.isin(), row.name(), row.currency(), null, null)).id();
                        created++;
                    }
                }
                transactionService.create(portfolioId, new TransactionRequest(row.type(), row.tradeDate(), holdingId,
                        row.quantity(), row.price(), row.fee(), null, null, null, "Imported", row.priceCurrency()));
            } catch (ErrorResponseException e) { // includes ResponseStatusException (404, 409)
                String why = e.getBody().getDetail() != null ? e.getBody().getDetail() : e.getMessage();
                throw ApiErrors.invalid("rows[" + i + "]", "Row " + (i + 1) + " (" + row.type() + " " + row.symbol()
                        + " on " + row.tradeDate() + "): " + why + " Nothing was imported.");
            }
        }
        return new ImportResponse(rows.size(), created);
    }

    private Optional<Holding> findBySymbol(long portfolioId, String symbol, String currency) {
        var sameSymbol = holdings.findByPortfolioIdOrderBySymbolAsc(portfolioId).stream()
                .filter(h -> h.getSymbol().equalsIgnoreCase(symbol.strip()))
                .toList();
        for (var h : sameSymbol) {
            if (!h.getCurrency().equals(currency)) {
                throw ApiErrors.invalid("currency", symbol + " is held in " + h.getCurrency() + ", not " + currency + ".");
            }
        }
        return sameSymbol.stream().findFirst();
    }

    /** ISIN first (unique), then the exact symbol, then the symbol without exchange suffix ("HSBA" -> "HSBA.L"). */
    private static Optional<Holding> matchHolding(List<Holding> existing, ImportRowParser.Parsed p) {
        if (p.isin() != null) {
            var byIsin = existing.stream().filter(h -> p.isin().equalsIgnoreCase(h.getIsin())).findFirst();
            if (byIsin.isPresent()) {
                return byIsin;
            }
        }
        if (p.symbol() == null) {
            return Optional.empty();
        }
        var exact = existing.stream().filter(h -> h.getSymbol().equalsIgnoreCase(p.symbol())).findFirst();
        if (exact.isPresent()) {
            return exact;
        }
        var byRoot = existing.stream()
                .filter(h -> h.getSymbol().contains(".") && h.getSymbol().substring(0, h.getSymbol().indexOf('.')).equalsIgnoreCase(p.symbol()))
                .filter(h -> p.currency() == null || h.getCurrency().equals(p.currency()))
                .toList();
        return byRoot.size() == 1 ? Optional.of(byRoot.getFirst()) : Optional.empty();
    }

    /** Yahoo search by ISIN, then symbol, then name. A failing search only means no suggestion. */
    private Optional<InstrumentMatch> suggest(ImportRowParser.Parsed p, Map<String, Optional<InstrumentMatch>> cache) {
        for (String query : new String[] {p.isin(), p.symbol(), p.name()}) {
            if (query == null) {
                continue;
            }
            var result = cache.computeIfAbsent(query, q -> {
                try {
                    return marketData.search(q).stream().findFirst();
                } catch (MarketDataUnavailableException e) {
                    return Optional.empty();
                }
            });
            if (result.isPresent()) {
                return result;
            }
        }
        return Optional.empty();
    }

    /** Same date, type, quantity and price (in the holding's currency) as a trade already saved. */
    private static boolean isDuplicate(List<PortfolioTransaction> trades, ImportRowParser.Parsed p, String holdingCurrency) {
        if (p.tradeDate() == null || p.type() == null || p.quantity() == null || p.price() == null) {
            return false;
        }
        BigDecimal price;
        try {
            price = PriceUnits.toHoldingCurrency(p.price(), p.priceCurrency(), holdingCurrency);
        } catch (IllegalArgumentException e) {
            return false;
        }
        return trades.stream().anyMatch(t -> t.getTradeDate().equals(p.tradeDate()) && t.getType() == p.type()
                && t.getQuantity().compareTo(p.quantity()) == 0 && t.getPrice().compareTo(price) == 0);
    }
}
