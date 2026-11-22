package com.morediv.marketdata;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/marketdata")
class MarketDataController {

    private final MarketDataProvider provider;

    MarketDataController(MarketDataProvider provider) {
        this.provider = provider;
    }

    /** Stocks, ETFs and funds matching a name, ticker or ISIN fragment. */
    @GetMapping("/search")
    List<InstrumentMatch> search(@RequestParam @NotBlank @Size(max = 50) String q) {
        return provider.search(q);
    }

    @GetMapping("/quote/{symbol}")
    Quote quote(@PathVariable @Pattern(regexp = "[A-Za-z0-9.^=-]{1,20}", message = "is not a valid symbol") String symbol) {
        return provider.quote(symbol);
    }

    @ExceptionHandler(UnknownSymbolException.class)
    ProblemDetail unknownSymbol(UnknownSymbolException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    /** 503 so the frontend can say "try again later" and let the user type values by hand. */
    @ExceptionHandler(MarketDataUnavailableException.class)
    ProblemDetail unavailable(MarketDataUnavailableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Market data is temporarily unavailable. You can still enter the details yourself.");
    }
}
