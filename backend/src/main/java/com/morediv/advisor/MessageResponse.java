package com.morediv.advisor;

import java.time.Instant;

record MessageResponse(long id, AdvisorMessage.Role role, String content, Instant createdAt) {

    static MessageResponse from(AdvisorMessage m) {
        return new MessageResponse(m.getId(), m.getRole(), m.getContent(), m.getCreatedAt());
    }
}
