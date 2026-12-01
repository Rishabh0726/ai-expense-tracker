package com.expensetracker.splittingservice.service;

import java.math.BigDecimal;
import java.util.UUID;

public record RawSettlement(
        UUID fromUserId,
        UUID toUserId,
        BigDecimal amount
) {
}
