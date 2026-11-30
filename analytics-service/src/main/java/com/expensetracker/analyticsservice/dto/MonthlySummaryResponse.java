package com.expensetracker.analyticsservice.dto;

import java.math.BigDecimal;

public record MonthlySummaryResponse(
        String month,
        String currency,
        BigDecimal totalExpenses,
        int transactionCount,
        BigDecimal averageDailySpending,
        ExpenseCategory topCategory,
        BigDecimal topCategoryAmount,
        PreviousMonthComparison previousMonthComparison
) {
}
