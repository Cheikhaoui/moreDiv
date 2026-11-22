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

/** One visible chat message. Immutable once saved. */
@Entity
@Table(name = "advisor_message")
class AdvisorMessage {

    enum Role { USER, ASSISTANT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private long userId;

    /** null for the overall chat about all of the user's portfolios. */
    @Column(name = "portfolio_id", updatable = false)
    private Long portfolioId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private Role role;

    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String content;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AdvisorMessage() {
    }

    AdvisorMessage(long userId, Long portfolioId, Role role, String content) {
        this.userId = userId;
        this.portfolioId = portfolioId;
        this.role = role;
        this.content = content;
    }

    Long getId() { return id; }
    Role getRole() { return role; }
    String getContent() { return content; }
    Instant getCreatedAt() { return createdAt; }
}
