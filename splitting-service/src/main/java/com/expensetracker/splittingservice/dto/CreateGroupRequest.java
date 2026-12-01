package com.expensetracker.splittingservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateGroupRequest(
        @NotBlank(message = "Group name is required")
        @Size(min = 1, max = 100, message = "Group name must not exceed 100 characters")
        String name
) {
}
