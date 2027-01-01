package com.morediv.advisor;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface SavedBuyPlanRepository extends JpaRepository<SavedBuyPlan, Long> {

    Optional<SavedBuyPlan> findByUserIdAndMonth(long userId, LocalDate month);

    List<SavedBuyPlan> findByUserIdOrderByMonthDesc(long userId);
}
