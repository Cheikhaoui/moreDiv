package com.morediv.portfolio;

import com.morediv.auth.CurrentUser;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
class PortfolioService {

    private final PortfolioRepository repository;
    private final CurrentUser currentUser;

    PortfolioService(PortfolioRepository repository, CurrentUser currentUser) {
        this.repository = repository;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    List<PortfolioResponse> list() {
        return repository.findByUserIdOrderByNameAsc(currentUser.id()).stream()
                .map(PortfolioResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    PortfolioResponse get(long id) {
        return PortfolioResponse.from(find(id));
    }

    PortfolioResponse create(PortfolioRequest request) {
        long userId = currentUser.id();
        String name = request.name().strip();
        if (repository.existsByUserIdAndName(userId, name)) {
            throw nameTaken(name);
        }
        var portfolio = new Portfolio(userId, name, blankToNull(request.broker()),
                request.baseCurrency(), request.margin());
        return PortfolioResponse.from(repository.saveAndFlush(portfolio));
    }

    PortfolioResponse update(long id, PortfolioRequest request) {
        var portfolio = find(id);
        String name = request.name().strip();
        if (repository.existsByUserIdAndNameAndIdNot(portfolio.getUserId(), name, id)) {
            throw nameTaken(name);
        }
        portfolio.update(name, blankToNull(request.broker()), request.baseCurrency(), request.margin());
        // flush so updatedAt in the response reflects the write
        return PortfolioResponse.from(repository.saveAndFlush(portfolio));
    }

    void delete(long id) {
        repository.delete(find(id));
    }

    /** For the other services in this feature: the current user's portfolio, or 404. */
    @Transactional(readOnly = true)
    Portfolio requireOwned(long id) {
        return find(id);
    }

    private Portfolio find(long id) {
        // Another user's portfolio is reported as "not found", never "forbidden", so ids don't leak.
        return repository.findByIdAndUserId(id, currentUser.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Portfolio " + id + " not found"));
    }

    private static ResponseStatusException nameTaken(String name) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "A portfolio named '" + name + "' already exists");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
