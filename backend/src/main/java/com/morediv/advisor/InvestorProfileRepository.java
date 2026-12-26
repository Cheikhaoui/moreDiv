package com.morediv.advisor;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface InvestorProfileRepository extends JpaRepository<InvestorProfile, Long> {

    Optional<InvestorProfile> findByUserId(long userId);
}
