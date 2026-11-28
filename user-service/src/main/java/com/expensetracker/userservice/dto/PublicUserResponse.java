package com.expensetracker.userservice.dto;

import java.util.UUID;

public record PublicUserResponse(
        UUID id,
        String fullName
) {
}
