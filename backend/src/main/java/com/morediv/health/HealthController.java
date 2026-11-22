package com.morediv.health;

import java.time.Instant;
import javax.sql.DataSource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Simple app-level health check for the frontend. Actuator's /actuator/health
 * remains the operational endpoint; this one is a stable, documented API contract.
 */
@RestController
@RequestMapping("/api/health")
class HealthController {

    private final DataSource dataSource;

    HealthController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping
    HealthResponse health() {
        return new HealthResponse("UP", databaseReachable() ? "UP" : "DOWN", Instant.now());
    }

    private boolean databaseReachable() {
        try (var connection = dataSource.getConnection()) {
            return connection.isValid(2);
        } catch (Exception e) {
            return false;
        }
    }

    record HealthResponse(String status, String database, Instant timestamp) {}
}
