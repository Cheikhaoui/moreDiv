package com.morediv.portfolio;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/portfolios/{portfolioId}/holdings")
class HoldingController {

    private final HoldingService service;
    private final HoldingValuationService valuationService;

    HoldingController(HoldingService service, HoldingValuationService valuationService) {
        this.service = service;
        this.valuationService = valuationService;
    }

    /** Current price, market value and unrealized gain of each open holding. Separate from the list so the
     *  page can show holdings at once and fill in prices when they arrive. */
    @GetMapping("/valuations")
    List<HoldingValuationResponse> valuations(@PathVariable long portfolioId) {
        return valuationService.valuations(portfolioId);
    }

    @GetMapping
    List<HoldingResponse> list(@PathVariable long portfolioId) {
        return service.list(portfolioId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    HoldingResponse create(@PathVariable long portfolioId, @Valid @RequestBody HoldingRequest request) {
        return service.create(portfolioId, request);
    }

    /** Corrects symbol, currency, name etc.; the holding's trades are kept. */
    @PutMapping("/{holdingId}")
    HoldingResponse update(@PathVariable long portfolioId, @PathVariable long holdingId,
                           @Valid @RequestBody HoldingUpdateRequest request) {
        return service.update(portfolioId, holdingId, request);
    }

    @DeleteMapping("/{holdingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long portfolioId, @PathVariable long holdingId) {
        service.delete(portfolioId, holdingId);
    }
}
