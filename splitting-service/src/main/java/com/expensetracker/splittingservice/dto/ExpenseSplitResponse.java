package com.expensetracker.splittingservice.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record ExpenseSplitResponse(
        UUID id,
        UUID userId,
        BigDecimal amountOwed
) {
}
