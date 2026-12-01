package com.expensetracker.splittingservice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record SharedExpenseResponse(
        UUID id,
        UUID groupId,
        UUID paidBy,
        String title,
        BigDecimal totalAmount,
        String splitType,
        LocalDate expenseDate,
        LocalDateTime createdAt,
        List<ExpenseSplitResponse> splits
) {
}
