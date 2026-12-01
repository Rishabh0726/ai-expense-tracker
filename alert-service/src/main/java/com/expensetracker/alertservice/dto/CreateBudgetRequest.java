package com.expensetracker.alertservice.dto;

import com.expensetracker.alertservice.entity.ExpenseCategory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;

public record CreateBudgetRequest(
        @NotNull(message = "Category is required")
        ExpenseCategory category,

        @NotNull(message = "Monthly limit is required")
        @DecimalMin(value = "0.01", message = "Monthly limit must be greater than zero")
        @Digits(integer = 10, fraction = 2, message = "Monthly limit can have at most 2 decimal places")
        BigDecimal monthlyLimit,

        @NotNull(message = "Month is required")
        @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "Month must be in YYYY-MM format")
        String month
) {
}
