package com.expensetracker.splittingservice.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record SettlementResponse(
        UUID fromUserId,
        String fromUserName,
        UUID toUserId,
        String toUserName,
        BigDecimal amount
) {
}
