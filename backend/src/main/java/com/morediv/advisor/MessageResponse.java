package com.morediv.advisor;

import java.time.Instant;

/** @param model the model that wrote an answer (e.g. "Claude Opus 5.6"); null for questions and older answers */
record MessageResponse(long id, AdvisorMessage.Role role, String content, String model, Instant createdAt) {

    static MessageResponse from(AdvisorMessage m) {
        return new MessageResponse(m.getId(), m.getRole(), m.getContent(), m.getModel(), m.getCreatedAt());
    }
}
