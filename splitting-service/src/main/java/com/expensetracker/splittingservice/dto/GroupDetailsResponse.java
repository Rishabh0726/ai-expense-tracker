package com.expensetracker.splittingservice.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record GroupDetailsResponse(
        UUID id,
        String name,
        UUID createdBy,
        LocalDateTime createdAt,
        List<GroupMemberResponse> members
) {
}
