package com.morediv.portfolio;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/api/portfolios")
class PortfolioController {

    private final PortfolioService service;
    private final MarginMetricsService metrics;

    PortfolioController(PortfolioService service, MarginMetricsService metrics) {
        this.service = service;
        this.metrics = metrics;
    }

    @GetMapping
    List<PortfolioResponse> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    PortfolioResponse get(@PathVariable long id) {
        return service.get(id);
    }

    /** Holdings at live prices minus the margin loan, in the base currency. Separate so the list loads fast. */
    @GetMapping("/{id}/value")
    PortfolioValueResponse value(@PathVariable long id) {
        return PortfolioValueResponse.from(metrics.metrics(id));
    }

    @PostMapping
    ResponseEntity<PortfolioResponse> create(@Valid @RequestBody PortfolioRequest request) {
        var created = service.create(request);
        return ResponseEntity.created(URI.create("/api/portfolios/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    PortfolioResponse update(@PathVariable long id, @Valid @RequestBody PortfolioRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long id) {
        service.delete(id);
    }
}
