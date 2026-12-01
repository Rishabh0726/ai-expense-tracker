package com.expensetracker.alertservice.dto;

import com.expensetracker.alertservice.entity.ExpenseCategory;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record CategoryTotalResponse(
        UUID userId,
        ExpenseCategory category,
        String month,
        BigDecimal totalSpent,
        LocalDateTime evaluatedAt
) {
}
