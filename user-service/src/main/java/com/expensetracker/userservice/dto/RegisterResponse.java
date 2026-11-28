package com.expensetracker.userservice.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record RegisterResponse(
        UUID id,
        String fullName,
        String email,
        LocalDateTime createdAt
) {
}
