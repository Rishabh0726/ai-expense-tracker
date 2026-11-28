package com.expensetracker.userservice.dto;

public record AuthResponse(
        String token,
        String tokenType,
        long expiresIn
) {
}
