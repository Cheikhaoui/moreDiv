package com.morediv.advisor;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface AdvisorMessageRepository extends JpaRepository<AdvisorMessage, Long> {

    List<AdvisorMessage> findBySessionIdOrderByIdAsc(long sessionId);

    /** Newest first; reverse for the conversation order. */
    List<AdvisorMessage> findTop20BySessionIdOrderByIdDesc(long sessionId);
}
