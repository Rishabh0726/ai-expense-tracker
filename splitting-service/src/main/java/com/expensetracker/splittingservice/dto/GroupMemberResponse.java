package com.expensetracker.splittingservice.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record GroupMemberResponse(
        UUID userId,
        String fullName,
        LocalDateTime joinedAt
) {
}
