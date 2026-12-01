package com.expensetracker.splittingservice.client;

import java.util.UUID;

public record PublicUserResponse(
        UUID id,
        String fullName
) {
}
