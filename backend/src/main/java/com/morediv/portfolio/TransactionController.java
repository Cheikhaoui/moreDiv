package com.morediv.portfolio;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/portfolios/{portfolioId}")
class TransactionController {

    private final TransactionService service;

    TransactionController(TransactionService service) {
        this.service = service;
    }

    @GetMapping("/transactions")
    List<TransactionResponse> list(@PathVariable long portfolioId) {
        return service.list(portfolioId);
    }

    @PostMapping("/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    TransactionResponse create(@PathVariable long portfolioId, @Valid @RequestBody TransactionRequest request) {
        return service.create(portfolioId, request);
    }

    @DeleteMapping("/transactions/{transactionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long portfolioId, @PathVariable long transactionId) {
        service.delete(portfolioId, transactionId);
    }

    /** Cash per currency, derived from every transaction. Negative = margin loan. */
    @GetMapping("/cash")
    List<CashBalanceResponse> cash(@PathVariable long portfolioId) {
        return service.cash(portfolioId);
    }
}
