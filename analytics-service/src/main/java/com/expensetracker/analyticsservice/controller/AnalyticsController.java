package com.expensetracker.analyticsservice.controller;

import com.expensetracker.analyticsservice.dto.AiInsightResponse;
import com.expensetracker.analyticsservice.dto.CategoryBreakdownResponse;
import com.expensetracker.analyticsservice.dto.GenerateInsightRequest;
import com.expensetracker.analyticsservice.dto.MonthlySummaryResponse;
import com.expensetracker.analyticsservice.dto.MonthlyTrendResponse;
import com.expensetracker.analyticsservice.dto.PagedAiInsightResponse;
import com.expensetracker.analyticsservice.exception.ErrorResponse;
import com.expensetracker.analyticsservice.exception.InvalidRequestException;
import com.expensetracker.analyticsservice.service.AiInsightService;
import com.expensetracker.analyticsservice.service.AnalyticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/analytics")
@Tag(name = "Analytics", description = "Deterministic financial analytics, category breakdowns, monthly trends, and AI insights")
@SecurityRequirement(name = "bearerAuth")
public class AnalyticsController {

    private final AnalyticsService analyticsService;
    private final AiInsightService aiInsightService;

    public AnalyticsController(AnalyticsService analyticsService, AiInsightService aiInsightService) {
        this.analyticsService = analyticsService;
        this.aiInsightService = aiInsightService;
    }

    @GetMapping("/summary")
    @Operation(
            summary = "Get monthly financial summary",
            description = "Retrieves spending totals, transaction count, average daily spending, top category, and comparison against the previous calendar month. Note: current incomplete month totals are compared directly against the complete previous calendar month."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Monthly summary retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid month format or future month requested",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - invalid or missing JWT",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream Expense Service error",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - downstream service unavailable",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<MonthlySummaryResponse> getMonthlySummary(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Reporting month in YYYY-MM format. Defaults to current UTC month if omitted.", example = "2026-03")
            @RequestParam(required = false) String month) {
        YearMonth parsedMonth = parseOptionalYearMonth(month);
        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, parsedMonth);
        return ResponseEntity.ok(summary);
    }

    @GetMapping("/categories")
    @Operation(
            summary = "Get category breakdown",
            description = "Retrieves spending distribution grouped by category, including totals, transaction counts, and exact percentages for the specified month."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Category breakdown retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid month format or future month requested",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - invalid or missing JWT",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream Expense Service error",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - downstream service unavailable",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<List<CategoryBreakdownResponse>> getCategoryBreakdown(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Reporting month in YYYY-MM format. Defaults to current UTC month if omitted.", example = "2026-03")
            @RequestParam(required = false) String month) {
        YearMonth parsedMonth = parseOptionalYearMonth(month);
        List<CategoryBreakdownResponse> breakdown = analyticsService.getCategoryBreakdown(jwt, parsedMonth);
        return ResponseEntity.ok(breakdown);
    }

    @GetMapping("/top-categories")
    @Operation(
            summary = "Get top spending categories",
            description = "Retrieves top spending categories sorted in descending order by amount with alphabetical tie-breaking. Default limit is 5, allowed range is 1 to 10."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Top categories retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid parameter (month format, future month, or limit outside 1-10)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - invalid or missing JWT",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream Expense Service error",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - downstream service unavailable",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<List<CategoryBreakdownResponse>> getTopCategories(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Reporting month in YYYY-MM format. Defaults to current UTC month if omitted.", example = "2026-03")
            @RequestParam(required = false) String month,
            @Parameter(description = "Number of top categories to return. Default: 5, Allowed range: 1 to 10.", example = "5")
            @RequestParam(required = false) String limit) {
        YearMonth parsedMonth = parseOptionalYearMonth(month);
        Integer parsedLimit = parseOptionalInteger(limit, "limit");
        List<CategoryBreakdownResponse> topCategories = analyticsService.getTopCategories(jwt, parsedMonth, parsedLimit);
        return ResponseEntity.ok(topCategories);
    }

    @GetMapping("/monthly")
    @Operation(
            summary = "Get historical monthly spending trends",
            description = "Retrieves sequential chronological spending trends up to the current UTC calendar month. Default months count is 6, allowed range is 1 to 12."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Monthly trends retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid months parameter outside allowed range 1-12",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - invalid or missing JWT",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream Expense Service error",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - downstream service unavailable",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<List<MonthlyTrendResponse>> getMonthlyTrends(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Number of chronological months to retrieve. Default: 6, Allowed range: 1 to 12.", example = "6")
            @RequestParam(required = false) String months) {
        Integer parsedMonths = parseOptionalInteger(months, "months");
        List<MonthlyTrendResponse> trends = analyticsService.getMonthlyTrends(jwt, parsedMonths);
        return ResponseEntity.ok(trends);
    }

    @PostMapping("/insights")
    @Operation(
            summary = "Generate and persist AI spending insights",
            description = "Generates new AI budgeting insights and recommendations for the specified reporting month using Google Gemini, persisting the result and financial snapshot. Note: each call creates a new insight record and consumes Gemini API quota. Only aggregate financial data is sent to the AI provider."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "AI insight generated and persisted successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid month format or future month requested",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - invalid or missing JWT",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "Unprocessable Entity - no expenses recorded for the requested month",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream Expense Service failure",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - Gemini AI provider unavailable or API key missing",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<AiInsightResponse> generateInsight(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody(required = false) GenerateInsightRequest request) {
        String monthStr = (request != null) ? request.month() : null;
        YearMonth parsedMonth = parseOptionalYearMonth(monthStr);
        AiInsightResponse response = aiInsightService.generateInsight(jwt, parsedMonth);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/insights")
    @Operation(
            summary = "Get paginated AI insight history",
            description = "Retrieves previously generated insights and historical financial snapshots for the authenticated user, sorted in descending order by generation timestamp. This endpoint reads only from the local database and does not invoke Gemini or Expense Service."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Paginated insight history retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid month or pagination parameters",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - invalid or missing JWT",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<PagedAiInsightResponse> getInsightHistory(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Optional reporting month filter in YYYY-MM format.", example = "2026-03")
            @RequestParam(required = false) String month,
            @Parameter(description = "Zero-indexed page number. Default: 0.", example = "0")
            @RequestParam(required = false) String page,
            @Parameter(description = "Page size between 1 and 100. Default: 10.", example = "10")
            @RequestParam(required = false) String size) {
        YearMonth parsedMonth = parseOptionalYearMonth(month);
        Integer parsedPage = parseOptionalInteger(page, "page");
        Integer parsedSize = parseOptionalInteger(size, "size");
        PagedAiInsightResponse history = aiInsightService.getInsightHistory(jwt, parsedMonth, parsedPage, parsedSize);
        return ResponseEntity.ok(history);
    }

    private YearMonth parseOptionalYearMonth(String monthStr) {
        if (monthStr == null) {
            return null;
        }
        if (monthStr.isBlank()) {
            throw new InvalidRequestException("Reporting month must not be blank when provided");
        }
        String trimmed = monthStr.trim();
        if (trimmed.length() != 7 || trimmed.charAt(4) != '-') {
            throw new InvalidRequestException("Invalid month format: " + monthStr + ". Expected format is YYYY-MM");
        }
        try {
            return YearMonth.parse(trimmed);
        } catch (DateTimeParseException ex) {
            throw new InvalidRequestException("Invalid month value: " + monthStr + ". Expected format is YYYY-MM");
        }
    }

    private Integer parseOptionalInteger(String valueStr, String paramName) {
        if (valueStr == null) {
            return null;
        }
        if (valueStr.isBlank()) {
            throw new InvalidRequestException(paramName + " parameter must not be blank when provided");
        }
        try {
            return Integer.valueOf(valueStr.trim());
        } catch (NumberFormatException ex) {
            throw new InvalidRequestException("Invalid " + paramName + " parameter: " + valueStr + ". Must be an integer");
        }
    }
}
