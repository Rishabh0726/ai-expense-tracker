package com.expensetracker.analyticsservice.dto;

import java.util.List;

public record GeminiInsightResult(
        String insightText,
        List<String> recommendations
) {
}
