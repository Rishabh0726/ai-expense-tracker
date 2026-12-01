package com.expensetracker.splittingservice.service;

import java.math.BigDecimal;
import java.util.UUID;

public record MemberFinancialSummary(
        UUID userId,
        BigDecimal totalPaid,
        BigDecimal totalOwed,
        BigDecimal netBalance
) {
}
