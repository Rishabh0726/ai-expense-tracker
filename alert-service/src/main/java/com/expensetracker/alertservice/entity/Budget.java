package com.expensetracker.alertservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "budgets")
public class Budget {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "user_id", length = 36, nullable = false, updatable = false)
    private String userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", length = 50, nullable = false, updatable = false)
    private ExpenseCategory category;

    @Column(name = "monthly_limit", precision = 12, scale = 2, nullable = false)
    private BigDecimal monthlyLimit;

    @Column(name = "month", length = 7, nullable = false, updatable = false)
    private String month;

    @Column(name = "last_evaluated_total", precision = 16, scale = 2, nullable = false)
    private BigDecimal lastEvaluatedTotal;

    @Column(name = "last_evaluated_at")
    private LocalDateTime lastEvaluatedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Budget() {
    }

    public Budget(UUID id, UUID userId, ExpenseCategory category, BigDecimal monthlyLimit, String month, LocalDateTime createdAt) {
        this.id = id != null ? id.toString() : UUID.randomUUID().toString();
        this.userId = Objects.requireNonNull(userId, "userId must not be null").toString();
        this.category = Objects.requireNonNull(category, "category must not be null");
        this.monthlyLimit = Objects.requireNonNull(monthlyLimit, "monthlyLimit must not be null");
        this.month = Objects.requireNonNull(month, "month must not be null");
        this.lastEvaluatedTotal = BigDecimal.ZERO.setScale(2, java.math.RoundingMode.UNNECESSARY);
        this.createdAt = createdAt != null ? createdAt : LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    public UUID getId() {
        return id != null ? UUID.fromString(id) : null;
    }

    public UUID getUserId() {
        return userId != null ? UUID.fromString(userId) : null;
    }

    public ExpenseCategory getCategory() {
        return category;
    }

    public BigDecimal getMonthlyLimit() {
        return monthlyLimit;
    }

    public void setMonthlyLimit(BigDecimal monthlyLimit, LocalDateTime updatedAt) {
        this.monthlyLimit = Objects.requireNonNull(monthlyLimit, "monthlyLimit must not be null");
        this.updatedAt = updatedAt != null ? updatedAt : LocalDateTime.now();
    }

    public String getMonth() {
        return month;
    }

    public BigDecimal getLastEvaluatedTotal() {
        return lastEvaluatedTotal;
    }

    public void setLastEvaluatedTotal(BigDecimal lastEvaluatedTotal) {
        this.lastEvaluatedTotal = lastEvaluatedTotal != null
                ? lastEvaluatedTotal.setScale(2, java.math.RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, java.math.RoundingMode.UNNECESSARY);
    }

    public LocalDateTime getLastEvaluatedAt() {
        return lastEvaluatedAt;
    }

    public void setLastEvaluatedAt(LocalDateTime lastEvaluatedAt) {
        this.lastEvaluatedAt = lastEvaluatedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
