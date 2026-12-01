package com.expensetracker.alertservice.dto;

import com.expensetracker.alertservice.entity.AlertType;
import java.time.LocalDateTime;
import java.util.UUID;

public record AlertResponse(
        UUID id,
        UUID userId,
        UUID budgetId,
        String message,
        AlertType alertType,
        LocalDateTime triggeredAt,
        boolean isRead
) {
}
