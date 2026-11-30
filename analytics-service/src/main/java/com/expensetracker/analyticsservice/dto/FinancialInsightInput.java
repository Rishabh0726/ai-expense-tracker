package com.expensetracker.analyticsservice.dto;

import java.math.BigDecimal;
import java.util.List;

public record FinancialInsightInput(
        String month,
        String currency,
        BigDecimal totalExpenses,
        int transactionCount,
        BigDecimal averageDailySpending,
        ExpenseCategory topCategory,
        BigDecimal topCategoryAmount,
        List<CategoryBreakdownResponse> categoryBreakdown,
        String previousMonth,
        BigDecimal previousMonthTotal,
        BigDecimal difference,
        BigDecimal percentageChange,
        SpendingDirection spendingDirection,
        boolean isIncompleteMonth
) {
}
