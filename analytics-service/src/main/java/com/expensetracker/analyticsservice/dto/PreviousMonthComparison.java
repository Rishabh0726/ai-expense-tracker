package com.expensetracker.analyticsservice.dto;

import java.math.BigDecimal;

public record PreviousMonthComparison(
        String previousMonth,
        BigDecimal previousMonthTotal,
        BigDecimal difference,
        BigDecimal percentageChange,
        SpendingDirection direction
) {
}
