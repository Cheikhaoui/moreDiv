package com.morediv.portfolio;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Every query is scoped by user id so one user can never read another user's portfolios. */
interface PortfolioRepository extends JpaRepository<Portfolio, Long> {

    List<Portfolio> findByUserIdOrderByNameAsc(long userId);

    Optional<Portfolio> findByIdAndUserId(long id, long userId);

    boolean existsByUserIdAndName(long userId, String name);

    boolean existsByUserIdAndNameAndIdNot(long userId, String name, long id);
}
