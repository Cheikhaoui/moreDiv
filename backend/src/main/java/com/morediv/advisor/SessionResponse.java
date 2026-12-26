package com.morediv.advisor;

import java.time.Instant;

/** A chat in the list of chats. */
record SessionResponse(long id, String title, Instant updatedAt) {

    static SessionResponse from(AdvisorSession s) {
        return new SessionResponse(s.getId(), s.getTitle(), s.getUpdatedAt());
    }
}
