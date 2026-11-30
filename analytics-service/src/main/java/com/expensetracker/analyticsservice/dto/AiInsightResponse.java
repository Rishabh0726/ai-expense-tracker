package com.expensetracker.analyticsservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Schema(description = "Generated or historical AI insight response")
public record AiInsightResponse(
        @Schema(description = "Unique insight ID", example = "770e8400-e29b-41d4-a716-446655440002")
        UUID id,

        @Schema(description = "Reporting month", example = "2026-03")
        String month,

        @Schema(description = "AI generated insight analysis text", example = "Your food spending accounts for 75% of your total March expenses...")
        String insightText,

        @Schema(description = "List of 1 to 5 actionable budgeting recommendations")
        List<String> recommendations,

        @Schema(description = "AI model utilized for generation", example = "gemini-3.8-flash")
        String model,

        @Schema(description = "Financial aggregates snapshot used for generation")
        FinancialInsightInput summaryData,

        @Schema(description = "UTC timestamp when the insight was generated")
        LocalDateTime generatedAt
) {
}
