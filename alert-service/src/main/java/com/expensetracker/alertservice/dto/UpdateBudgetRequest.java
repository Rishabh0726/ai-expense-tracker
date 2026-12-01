package com.expensetracker.alertservice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record UpdateBudgetRequest(
        @NotNull(message = "Monthly limit is required")
        @DecimalMin(value = "0.01", message = "Monthly limit must be greater than zero")
        @Digits(integer = 10, fraction = 2, message = "Monthly limit can have at most 2 decimal places")
        BigDecimal monthlyLimit
) {
}
