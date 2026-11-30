package com.expensetracker.analyticsservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Request to generate AI insights for a specific month")
public record GenerateInsightRequest(
        @Schema(description = "Reporting month in YYYY-MM format. Defaults to current UTC month if omitted.", example = "2026-03")
        String month
) {
}
