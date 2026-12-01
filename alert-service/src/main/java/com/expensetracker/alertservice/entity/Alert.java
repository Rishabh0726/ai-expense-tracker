package com.expensetracker.alertservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "alerts")
public class Alert {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "user_id", length = 36, nullable = false, updatable = false)
    private String userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "budget_id", nullable = false, updatable = false)
    private Budget budget;

    @Column(name = "message", length = 500, nullable = false, updatable = false)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(name = "alert_type", length = 20, nullable = false, updatable = false)
    private AlertType alertType;

    @Column(name = "triggered_at", nullable = false, updatable = false)
    private LocalDateTime triggeredAt;

    @Column(name = "is_read", nullable = false)
    private boolean isRead;

    protected Alert() {
    }

    public Alert(UUID id, UUID userId, Budget budget, String message, AlertType alertType, LocalDateTime triggeredAt) {
        this.id = id != null ? id.toString() : UUID.randomUUID().toString();
        this.userId = Objects.requireNonNull(userId, "userId must not be null").toString();
        this.budget = Objects.requireNonNull(budget, "budget must not be null");
        this.message = Objects.requireNonNull(message, "message must not be null");
        this.alertType = Objects.requireNonNull(alertType, "alertType must not be null");
        this.triggeredAt = triggeredAt != null ? triggeredAt : LocalDateTime.now();
        this.isRead = false;
    }

    public UUID getId() {
        return id != null ? UUID.fromString(id) : null;
    }

    public UUID getUserId() {
        return userId != null ? UUID.fromString(userId) : null;
    }

    public Budget getBudget() {
        return budget;
    }

    public String getMessage() {
        return message;
    }

    public AlertType getAlertType() {
        return alertType;
    }

    public LocalDateTime getTriggeredAt() {
        return triggeredAt;
    }

    public boolean isRead() {
        return isRead;
    }

    public void setRead(boolean read) {
        isRead = read;
    }
}
