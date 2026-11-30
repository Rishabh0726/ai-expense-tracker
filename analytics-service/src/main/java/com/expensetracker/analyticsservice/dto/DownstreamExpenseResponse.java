package com.expensetracker.analyticsservice.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record DownstreamExpenseResponse(
        UUID id,
        UUID userId,
        String title,
        BigDecimal amount,
        ExpenseCategory category,
        String description,
        LocalDate expenseDate,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
