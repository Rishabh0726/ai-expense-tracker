package com.expensetracker.splittingservice.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record MemberBalanceResponse(
        UUID userId,
        String fullName,
        BigDecimal totalPaid,
        BigDecimal totalOwed,
        BigDecimal netBalance
) {
}
