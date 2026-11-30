package com.expensetracker.analyticsservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "Paginated insight history response")
public record PagedAiInsightResponse(
        @Schema(description = "List of insights for the current page")
        List<AiInsightResponse> content,

        @Schema(description = "Total number of insights", example = "42")
        long totalElements,

        @Schema(description = "Total number of pages", example = "5")
        int totalPages,

        @Schema(description = "Current page number (0-indexed)", example = "0")
        int currentPage
) {
}
