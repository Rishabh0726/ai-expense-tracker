package com.expensetracker.splittingservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "expense_splits")
public class ExpenseSplit {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private UUID id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "shared_expense_id", length = 36, nullable = false, updatable = false)
    private UUID sharedExpenseId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "user_id", length = 36, nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "amount_owed", precision = 12, scale = 2, nullable = false)
    private BigDecimal amountOwed;

    protected ExpenseSplit() {
    }

    public ExpenseSplit(UUID sharedExpenseId, UUID userId, BigDecimal amountOwed) {
        this.sharedExpenseId = sharedExpenseId;
        this.userId = userId;
        this.amountOwed = amountOwed;
    }

    public ExpenseSplit(UUID id, UUID sharedExpenseId, UUID userId, BigDecimal amountOwed) {
        this.id = id;
        this.sharedExpenseId = sharedExpenseId;
        this.userId = userId;
        this.amountOwed = amountOwed;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getSharedExpenseId() {
        return sharedExpenseId;
    }

    public void setSharedExpenseId(UUID sharedExpenseId) {
        this.sharedExpenseId = sharedExpenseId;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public BigDecimal getAmountOwed() {
        return amountOwed;
    }

    public void setAmountOwed(BigDecimal amountOwed) {
        this.amountOwed = amountOwed;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ExpenseSplit that = (ExpenseSplit) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
