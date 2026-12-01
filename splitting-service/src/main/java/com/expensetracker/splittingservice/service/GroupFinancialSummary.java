package com.expensetracker.splittingservice.service;

import java.math.BigDecimal;
import java.util.List;

public record GroupFinancialSummary(
        BigDecimal totalExpenses,
        List<MemberFinancialSummary> memberSummaries
) {
}
