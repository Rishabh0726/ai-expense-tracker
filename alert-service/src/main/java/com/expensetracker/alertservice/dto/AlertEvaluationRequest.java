package com.expensetracker.alertservice.dto;

import com.expensetracker.alertservice.entity.ExpenseCategory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record AlertEvaluationRequest(
        @NotNull(message = "User ID is required")
        UUID userId,

        @NotNull(message = "Category is required")
        ExpenseCategory category,

        @NotNull(message = "Month is required")
        @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "Month must be in YYYY-MM format")
        String month,

        @NotNull(message = "Committed total is required")
        @DecimalMin(value = "0.00", message = "Committed total must be greater than or equal to zero")
        @Digits(integer = 14, fraction = 2, message = "Committed total can have at most 2 decimal places")
        BigDecimal committedTotal,

        @NotNull(message = "Evaluated at timestamp is required")
        LocalDateTime evaluatedAt
) {
}
