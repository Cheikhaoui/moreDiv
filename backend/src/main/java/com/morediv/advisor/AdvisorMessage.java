package com.morediv.advisor;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;

/** One visible chat message of a session. Immutable once saved. */
@Entity
@Table(name = "advisor_message")
class AdvisorMessage {

    enum Role { USER, ASSISTANT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false, updatable = false)
    private long sessionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private Role role;

    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String content;

    /** The model that wrote an answer; null for questions and older answers. */
    @Column(updatable = false, length = 40)
    private String model;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AdvisorMessage() {
    }

    AdvisorMessage(long sessionId, Role role, String content) {
        this(sessionId, role, content, null);
    }

    AdvisorMessage(long sessionId, Role role, String content, String model) {
        this.sessionId = sessionId;
        this.role = role;
        this.content = content;
        this.model = model;
    }

    Long getId() { return id; }
    Role getRole() { return role; }
    String getContent() { return content; }
    String getModel() { return model; }
    Instant getCreatedAt() { return createdAt; }
}
