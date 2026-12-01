package com.expensetracker.alertservice.dto;

import com.expensetracker.alertservice.entity.ExpenseCategory;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record BudgetResponse(
        UUID id,
        UUID userId,
        ExpenseCategory category,
        BigDecimal monthlyLimit,
        String month,
        BigDecimal currentSpent,
        BigDecimal percentageUsed,
        LocalDateTime lastEvaluatedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
