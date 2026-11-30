package com.expensetracker.analyticsservice.dto;

import java.math.BigDecimal;

public record CategoryBreakdownResponse(
        ExpenseCategory category,
        BigDecimal totalAmount,
        int transactionCount,
        BigDecimal percentage
) {
}
