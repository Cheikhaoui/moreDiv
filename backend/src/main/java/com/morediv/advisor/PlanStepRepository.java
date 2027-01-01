package com.morediv.advisor;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface PlanStepRepository extends JpaRepository<PlanStep, Long> {

    List<PlanStep> findByPlanIdOrderById(long planId);

    Optional<PlanStep> findByPlanIdAndSymbol(long planId, String symbol);

    boolean existsByPlanId(long planId);
}
