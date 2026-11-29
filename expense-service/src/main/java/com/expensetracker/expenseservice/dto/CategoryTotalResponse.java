package com.expensetracker.expenseservice.dto;

import com.expensetracker.expenseservice.entity.ExpenseCategory;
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
