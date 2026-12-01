package com.expensetracker.splittingservice.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record ParticipantSplit(
        UUID userId,
        BigDecimal amountOwed
) {
}
