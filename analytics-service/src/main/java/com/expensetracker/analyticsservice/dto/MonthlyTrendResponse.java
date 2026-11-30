package com.expensetracker.analyticsservice.dto;

import java.math.BigDecimal;

public record MonthlyTrendResponse(
        String month,
        BigDecimal totalAmount,
        int transactionCount
) {
}
