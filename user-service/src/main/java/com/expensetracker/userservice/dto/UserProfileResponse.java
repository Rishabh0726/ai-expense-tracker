package com.expensetracker.userservice.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record UserProfileResponse(
        UUID id,
        String fullName,
        String email,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
