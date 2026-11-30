package com.expensetracker.analyticsservice.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expensetracker.analyticsservice.config.SecurityConfig;
import com.expensetracker.analyticsservice.dto.CategoryBreakdownResponse;
import com.expensetracker.analyticsservice.dto.ExpenseCategory;
import com.expensetracker.analyticsservice.dto.MonthlySummaryResponse;
import com.expensetracker.analyticsservice.dto.MonthlyTrendResponse;
import com.expensetracker.analyticsservice.dto.PreviousMonthComparison;
import com.expensetracker.analyticsservice.dto.SpendingDirection;
import com.expensetracker.analyticsservice.exception.BadGatewayException;
import com.expensetracker.analyticsservice.exception.GlobalExceptionHandler;
import com.expensetracker.analyticsservice.exception.InvalidRequestException;
import com.expensetracker.analyticsservice.exception.ServiceUnavailableException;
import com.expensetracker.analyticsservice.security.JwtConfig;
import com.expensetracker.analyticsservice.security.RestAccessDeniedHandler;
import com.expensetracker.analyticsservice.security.RestAuthenticationEntryPoint;
import com.expensetracker.analyticsservice.security.TestJwtHelper;
import com.expensetracker.analyticsservice.service.AnalyticsService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AnalyticsController.class)
@Import({
        SecurityConfig.class,
        JwtConfig.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class
})
@TestPropertySource(properties = {
        "jwt.secret=" + TestJwtHelper.TEST_SECRET,
        "jwt.issuer=" + TestJwtHelper.TEST_ISSUER,
        "jwt.audience=" + TestJwtHelper.TEST_AUDIENCE,
        "internal.service-secret=" + TestJwtHelper.TEST_INTERNAL_SECRET
})
class AnalyticsControllerWebMvcTest {

    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnalyticsService analyticsService;

    @MockitoBean
    private com.expensetracker.analyticsservice.service.AiInsightService aiInsightService;

    // ==========================================
    // 1. Successful Requests
    // ==========================================

    @Test
    @DisplayName("GET /summary with explicit month returns 200 with full fields")
    void getSummary_explicitMonth_returns200() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        YearMonth march = YearMonth.of(2026, 3);

        MonthlySummaryResponse response = new MonthlySummaryResponse(
                "2026-03",
                "INR",
                new BigDecimal("4000.00"),
                3,
                new BigDecimal("266.67"),
                ExpenseCategory.FOOD,
                new BigDecimal("3000.00"),
                new PreviousMonthComparison(
                        "2026-02",
                        new BigDecimal("2000.00"),
                        new BigDecimal("2000.00"),
                        new BigDecimal("100.00"),
                        SpendingDirection.INCREASED
                )
        );

        when(analyticsService.getMonthlySummary(any(Jwt.class), eq(march))).thenReturn(response);

        mockMvc.perform(get("/api/analytics/summary")
                        .param("month", "2026-03")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2026-03"))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.totalExpenses").value(4000.00))
                .andExpect(jsonPath("$.transactionCount").value(3))
                .andExpect(jsonPath("$.averageDailySpending").value(266.67))
                .andExpect(jsonPath("$.topCategory").value("FOOD"))
                .andExpect(jsonPath("$.topCategoryAmount").value(3000.00))
                .andExpect(jsonPath("$.previousMonthComparison.previousMonth").value("2026-02"))
                .andExpect(jsonPath("$.previousMonthComparison.previousMonthTotal").value(2000.00))
                .andExpect(jsonPath("$.previousMonthComparison.difference").value(2000.00))
                .andExpect(jsonPath("$.previousMonthComparison.percentageChange").value(100.00))
                .andExpect(jsonPath("$.previousMonthComparison.direction").value("INCREASED"));

        verify(analyticsService).getMonthlySummary(any(Jwt.class), eq(march));
    }

    @Test
    @DisplayName("GET /summary with omitted month passes null YearMonth to service")
    void getSummary_omittedMonth_passesNullToService() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        MonthlySummaryResponse response = new MonthlySummaryResponse(
                "2026-03",
                "INR",
                BigDecimal.ZERO,
                0,
                BigDecimal.ZERO,
                null,
                BigDecimal.ZERO,
                new PreviousMonthComparison("2026-02", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, SpendingDirection.UNCHANGED)
        );

        when(analyticsService.getMonthlySummary(any(Jwt.class), isNull())).thenReturn(response);

        mockMvc.perform(get("/api/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2026-03"))
                .andExpect(jsonPath("$.topCategory").doesNotExist())
                .andExpect(jsonPath("$.totalExpenses").value(0));

        verify(analyticsService).getMonthlySummary(any(Jwt.class), isNull());
    }

    @Test
    @DisplayName("GET /summary serialization with null percentageChange and null topCategory")
    void getSummary_nullPercentageAndTopCategory_serializesCorrectly() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        MonthlySummaryResponse response = new MonthlySummaryResponse(
                "2026-03",
                "INR",
                new BigDecimal("500.00"),
                1,
                new BigDecimal("33.33"),
                null,
                BigDecimal.ZERO,
                new PreviousMonthComparison("2026-02", BigDecimal.ZERO, new BigDecimal("500.00"), null, SpendingDirection.INCREASED)
        );

        when(analyticsService.getMonthlySummary(any(Jwt.class), isNull())).thenReturn(response);

        mockMvc.perform(get("/api/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topCategory").doesNotExist())
                .andExpect(jsonPath("$.previousMonthComparison.percentageChange").doesNotExist())
                .andExpect(jsonPath("$.previousMonthComparison.direction").value("INCREASED"));
    }

    @Test
    @DisplayName("GET /categories returns 200 with category list")
    void getCategories_validRequest_returns200() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        YearMonth march = YearMonth.of(2026, 3);

        List<CategoryBreakdownResponse> breakdown = List.of(
                new CategoryBreakdownResponse(ExpenseCategory.FOOD, new BigDecimal("1000.00"), 2, new BigDecimal("50.00")),
                new CategoryBreakdownResponse(ExpenseCategory.TRANSPORT, new BigDecimal("500.00"), 1, new BigDecimal("25.00"))
        );

        when(analyticsService.getCategoryBreakdown(any(Jwt.class), eq(march))).thenReturn(breakdown);

        mockMvc.perform(get("/api/analytics/categories")
                        .param("month", "2026-03")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].category").value("FOOD"))
                .andExpect(jsonPath("$[0].totalAmount").value(1000.00))
                .andExpect(jsonPath("$[0].percentage").value(50.00))
                .andExpect(jsonPath("$[1].category").value("TRANSPORT"));
    }

    @Test
    @DisplayName("GET /top-categories with explicit and default limit")
    void getTopCategories_explicitAndDefaultLimit_returns200() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        YearMonth march = YearMonth.of(2026, 3);

        List<CategoryBreakdownResponse> topList = List.of(
                new CategoryBreakdownResponse(ExpenseCategory.FOOD, new BigDecimal("1000.00"), 2, new BigDecimal("60.00"))
        );

        when(analyticsService.getTopCategories(any(Jwt.class), eq(march), eq(3))).thenReturn(topList);
        when(analyticsService.getTopCategories(any(Jwt.class), eq(march), isNull())).thenReturn(topList);

        // Explicit limit 3
        mockMvc.perform(get("/api/analytics/top-categories")
                        .param("month", "2026-03")
                        .param("limit", "3")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        // Default limit (omitted)
        mockMvc.perform(get("/api/analytics/top-categories")
                        .param("month", "2026-03")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        verify(analyticsService).getTopCategories(any(Jwt.class), eq(march), eq(3));
        verify(analyticsService).getTopCategories(any(Jwt.class), eq(march), isNull());
    }

    @Test
    @DisplayName("GET /monthly trends with explicit and default months")
    void getMonthlyTrends_explicitAndDefaultMonths_returns200() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        List<MonthlyTrendResponse> trends = List.of(
                new MonthlyTrendResponse("2026-01", new BigDecimal("100.00"), 1),
                new MonthlyTrendResponse("2026-02", BigDecimal.ZERO, 0),
                new MonthlyTrendResponse("2026-03", new BigDecimal("300.00"), 2)
        );

        when(analyticsService.getMonthlyTrends(any(Jwt.class), eq(3))).thenReturn(trends);
        when(analyticsService.getMonthlyTrends(any(Jwt.class), isNull())).thenReturn(trends);

        // Explicit months 3
        mockMvc.perform(get("/api/analytics/monthly")
                        .param("months", "3")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].month").value("2026-01"))
                .andExpect(jsonPath("$[0].totalAmount").value(100.00));

        // Default months (omitted)
        mockMvc.perform(get("/api/analytics/monthly")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        verify(analyticsService).getMonthlyTrends(any(Jwt.class), eq(3));
        verify(analyticsService).getMonthlyTrends(any(Jwt.class), isNull());
    }

    @Test
    @DisplayName("GET /categories empty month returns empty array")
    void getCategories_emptyMonth_returnsEmptyArray() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(analyticsService.getCategoryBreakdown(any(Jwt.class), any())).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/analytics/categories")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ==========================================
    // 2. Parameter Parsing & Boundary Validation
    // ==========================================

    @Test
    @DisplayName("Month parameter: Invalid format returns 400 Bad Request")
    void getSummary_invalidMonthFormat_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        mockMvc.perform(get("/api/analytics/summary")
                        .param("month", "202603")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid month format: 202603. Expected format is YYYY-MM"));

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Month parameter: Invalid calendar month returns 400 Bad Request")
    void getSummary_invalidCalendarMonth_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        mockMvc.perform(get("/api/analytics/summary")
                        .param("month", "2026-13")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid month value: 2026-13. Expected format is YYYY-MM"));

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Month parameter: Blank month string returns 400 Bad Request")
    void getSummary_blankMonthString_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        mockMvc.perform(get("/api/analytics/summary")
                        .param("month", "   ")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Reporting month must not be blank when provided"));

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Limit parameter: Non-numeric limit returns 400 Bad Request")
    void getTopCategories_nonNumericLimit_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        mockMvc.perform(get("/api/analytics/top-categories")
                        .param("limit", "abc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid limit parameter: abc. Must be an integer"));

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Limit parameter: Explicit blank limit returns 400 Bad Request")
    void getTopCategories_blankLimit_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        mockMvc.perform(get("/api/analytics/top-categories")
                        .param("limit", "   ")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("limit parameter must not be blank when provided"));

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Months parameter: Non-numeric months returns 400 Bad Request")
    void getMonthlyTrends_nonNumericMonths_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        mockMvc.perform(get("/api/analytics/monthly")
                        .param("months", "six")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid months parameter: six. Must be an integer"));

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Months parameter: Explicit blank months returns 400 Bad Request")
    void getMonthlyTrends_blankMonths_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        mockMvc.perform(get("/api/analytics/monthly")
                        .param("months", "   ")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("months parameter must not be blank when provided"));

        verifyNoInteractions(analyticsService);
    }

    // ==========================================
    // 3. Security & Ownership Isolation
    // ==========================================

    @Test
    @DisplayName("Security: Missing Authorization header returns 401")
    void getSummary_missingAuthHeader_returns401() throws Exception {
        mockMvc.perform(get("/api/analytics/summary"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Unauthorized"));

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Security: Invalid / tampered JWT token returns 401")
    void getSummary_tamperedJwt_returns401() throws Exception {
        mockMvc.perform(get("/api/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.token.value"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Security: Expired JWT token returns 401")
    void getSummary_expiredJwt_returns401() throws Exception {
        String expiredToken = TestJwtHelper.generateExpiredToken(USER_ID);

        mockMvc.perform(get("/api/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Security: JWT without expiration claim returns 401")
    void getSummary_jwtWithoutExpiration_returns401() throws Exception {
        String tokenWithoutExp = TestJwtHelper.generateTokenWithoutExpiration(USER_ID);

        mockMvc.perform(get("/api/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenWithoutExp))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Security: JWT with wrong issuer returns 401")
    void getSummary_wrongIssuer_returns401() throws Exception {
        String wrongIssuerToken = TestJwtHelper.generateTokenWithInvalidIssuer(USER_ID);

        mockMvc.perform(get("/api/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wrongIssuerToken))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Security: JWT with wrong audience returns 401")
    void getSummary_wrongAudience_returns401() throws Exception {
        String wrongAudienceToken = TestJwtHelper.generateTokenWithInvalidAudience(USER_ID);

        mockMvc.perform(get("/api/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wrongAudienceToken))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Security: JWT with non-UUID subject returns 401")
    void getSummary_nonUuidSubject_returns401() throws Exception {
        String nonUuidToken = TestJwtHelper.generateTokenWithInvalidSubject("not-a-uuid-subject");

        mockMvc.perform(get("/api/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + nonUuidToken))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("Security: Original authenticated JWT reaches AnalyticsService and spoofed headers ignored")
    void getSummary_originalJwtReachesServiceAndSpoofedHeadersIgnored() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        UUID spoofedUserId = UUID.randomUUID();

        MonthlySummaryResponse response = new MonthlySummaryResponse(
                "2026-03",
                "INR",
                BigDecimal.ZERO,
                0,
                BigDecimal.ZERO,
                null,
                BigDecimal.ZERO,
                new PreviousMonthComparison("2026-02", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, SpendingDirection.UNCHANGED)
        );

        when(analyticsService.getMonthlySummary(any(Jwt.class), any())).thenReturn(response);

        mockMvc.perform(get("/api/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("X-User-Id", spoofedUserId.toString())
                        .header("userId", spoofedUserId.toString()))
                .andExpect(status().isOk());

        ArgumentCaptor<Jwt> jwtCaptor = ArgumentCaptor.forClass(Jwt.class);
        verify(analyticsService).getMonthlySummary(jwtCaptor.capture(), any());
        assertThat(jwtCaptor.getValue().getSubject()).isEqualTo(USER_ID.toString());
        assertThat(jwtCaptor.getValue().getSubject()).isNotEqualTo(spoofedUserId.toString());
    }

    // ==========================================
    // 4. Exception Mapping
    // ==========================================

    @Test
    @DisplayName("Exception mapping: InvalidRequestException maps to 400")
    void getSummary_invalidRequestException_mapsTo400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(analyticsService.getMonthlySummary(any(Jwt.class), any()))
                .thenThrow(new InvalidRequestException("Reporting month cannot be in the future: 2026-04"));

        mockMvc.perform(get("/api/analytics/summary")
                        .param("month", "2026-04")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Reporting month cannot be in the future: 2026-04"));
    }

    @Test
    @DisplayName("Exception mapping: BadGatewayException maps to 502 with sanitized message")
    void getSummary_badGatewayException_mapsTo502() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(analyticsService.getMonthlySummary(any(Jwt.class), any()))
                .thenThrow(new BadGatewayException("Downstream Expense Service returned client error status 403"));

        mockMvc.perform(get("/api/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("Bad gateway response from downstream service"))
                .andExpect(jsonPath("$.status").value(502));
    }

    @Test
    @DisplayName("Exception mapping: ServiceUnavailableException maps to 503 with sanitized message")
    void getSummary_serviceUnavailableException_mapsTo503() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(analyticsService.getMonthlySummary(any(Jwt.class), any()))
                .thenThrow(new ServiceUnavailableException("Downstream Expense Service network failure"));

        mockMvc.perform(get("/api/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Downstream service unavailable"))
                .andExpect(jsonPath("$.status").value(503));
    }

    // ==========================================
    // 5. AI Insight Endpoints
    // ==========================================

    @Test
    @DisplayName("POST /insights with explicit month returns 201 Created")
    void generateInsight_explicitMonth_returns201() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        UUID insightId = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();

        com.expensetracker.analyticsservice.dto.AiInsightResponse response =
                new com.expensetracker.analyticsservice.dto.AiInsightResponse(
                        insightId,
                        "2026-03",
                        "Great budgeting discipline.",
                        List.of("Continue building emergency fund."),
                        "gemini-3.8-flash",
                        null,
                        now
                );

        when(aiInsightService.generateInsight(any(Jwt.class), eq(YearMonth.of(2026, 3)))).thenReturn(response);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/analytics/insights")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"month\": \"2026-03\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(insightId.toString()))
                .andExpect(jsonPath("$.month").value("2026-03"))
                .andExpect(jsonPath("$.insightText").value("Great budgeting discipline."))
                .andExpect(jsonPath("$.recommendations[0]").value("Continue building emergency fund."))
                .andExpect(jsonPath("$.model").value("gemini-3.8-flash"));

        verify(aiInsightService).generateInsight(any(Jwt.class), eq(YearMonth.of(2026, 3)));
    }

    @Test
    @DisplayName("POST /insights with empty body defaults month to null (current month)")
    void generateInsight_emptyBody_returns201() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        UUID insightId = UUID.randomUUID();

        com.expensetracker.analyticsservice.dto.AiInsightResponse response =
                new com.expensetracker.analyticsservice.dto.AiInsightResponse(
                        insightId,
                        "2026-03",
                        "Overview text.",
                        List.of("Recommendation 1"),
                        "gemini-3.8-flash",
                        null,
                        LocalDateTime.now()
                );

        when(aiInsightService.generateInsight(any(Jwt.class), isNull())).thenReturn(response);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/analytics/insights")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(insightId.toString()));

        verify(aiInsightService).generateInsight(any(Jwt.class), isNull());
    }

    @Test
    @DisplayName("POST /insights when no expenses recorded maps to 422 Unprocessable Entity")
    void generateInsight_noExpenses_returns422() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(aiInsightService.generateInsight(any(Jwt.class), eq(YearMonth.of(2026, 3))))
                .thenThrow(new com.expensetracker.analyticsservice.exception.UnprocessableEntityException("Cannot generate AI insight: no expenses recorded for month 2026-03"));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/analytics/insights")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"month\": \"2026-03\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.message").value("Cannot generate AI insight: no expenses recorded for month 2026-03"));
    }

    @Test
    @DisplayName("GET /insights returns 200 with paginated history")
    void getInsightHistory_returns200() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        UUID insightId = UUID.randomUUID();

        com.expensetracker.analyticsservice.dto.AiInsightResponse item =
                new com.expensetracker.analyticsservice.dto.AiInsightResponse(
                        insightId,
                        "2026-03",
                        "Summary text.",
                        List.of("Tip 1"),
                        "gemini-3.8-flash",
                        null,
                        LocalDateTime.now()
                );

        com.expensetracker.analyticsservice.dto.PagedAiInsightResponse pagedResponse =
                new com.expensetracker.analyticsservice.dto.PagedAiInsightResponse(
                        List.of(item),
                        1,
                        1,
                        0
                );

        when(aiInsightService.getInsightHistory(any(Jwt.class), eq(YearMonth.of(2026, 3)), eq(0), eq(10)))
                .thenReturn(pagedResponse);

        mockMvc.perform(get("/api/analytics/insights")
                        .param("month", "2026-03")
                        .param("page", "0")
                        .param("size", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(insightId.toString()))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.currentPage").value(0));
    }

    @Test
    @DisplayName("GET /insights with explicit blank pagination parameters returns 400")
    void getInsightHistory_blankPagination_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        mockMvc.perform(get("/api/analytics/insights")
                        .param("page", "   ")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("page parameter must not be blank when provided"));

        mockMvc.perform(get("/api/analytics/insights")
                        .param("size", "   ")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("size parameter must not be blank when provided"));

        verifyNoInteractions(aiInsightService);
    }

    // ==========================================
    // 6. Day 3E Regression: Request Body & Security on Insights
    // ==========================================

    @Test
    @DisplayName("POST /insights with empty JSON object {} returns 201 Created and passes null month")
    void generateInsight_emptyJsonObject_returns201() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        UUID insightId = UUID.randomUUID();

        com.expensetracker.analyticsservice.dto.AiInsightResponse response =
                new com.expensetracker.analyticsservice.dto.AiInsightResponse(
                        insightId,
                        "2026-03",
                        "Insight text.",
                        List.of("Rec 1"),
                        "gemini-3.8-flash",
                        null,
                        LocalDateTime.now()
                );

        when(aiInsightService.generateInsight(any(Jwt.class), isNull())).thenReturn(response);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/analytics/insights")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(insightId.toString()))
                .andExpect(jsonPath("$.month").value("2026-03"));

        verify(aiInsightService).generateInsight(any(Jwt.class), isNull());
    }

    @Test
    @DisplayName("POST /insights with malformed JSON body returns 400 Bad Request")
    void generateInsight_malformedJson_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/analytics/insights")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"month\": invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body or invalid field value"));

        verifyNoInteractions(aiInsightService);
    }

    @Test
    @DisplayName("POST /insights with invalid month format returns 400 Bad Request")
    void generateInsight_invalidMonthFormat_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/analytics/insights")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"month\": \"2026-13\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Invalid month value")));

        verifyNoInteractions(aiInsightService);
    }

    @Test
    @DisplayName("POST /insights with blank month returns 400 Bad Request")
    void generateInsight_blankMonth_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/analytics/insights")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"month\": \"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Reporting month must not be blank when provided"));

        verifyNoInteractions(aiInsightService);
    }

    @Test
    @DisplayName("Security: POST /insights without JWT returns 401 Unauthorized")
    void generateInsight_missingJwt_returns401() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/analytics/insights")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"month\": \"2026-03\"}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(aiInsightService);
    }

    @Test
    @DisplayName("Security: GET /insights without JWT returns 401 Unauthorized")
    void getInsightHistory_missingJwt_returns401() throws Exception {
        mockMvc.perform(get("/api/analytics/insights"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(aiInsightService);
    }

    @Test
    @DisplayName("Security: POST /insights ignores spoofed user header and passes authentic JWT")
    void generateInsight_spoofedHeaders_ignoredAndUsesJwtSubject() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        UUID spoofedUserId = UUID.randomUUID();

        com.expensetracker.analyticsservice.dto.AiInsightResponse response =
                new com.expensetracker.analyticsservice.dto.AiInsightResponse(
                        UUID.randomUUID(),
                        "2026-03",
                        "Text",
                        List.of("Rec"),
                        "gemini-3.8-flash",
                        null,
                        LocalDateTime.now()
                );

        when(aiInsightService.generateInsight(any(Jwt.class), eq(YearMonth.of(2026, 3)))).thenReturn(response);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/analytics/insights")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("X-User-Id", spoofedUserId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"month\": \"2026-03\"}"))
                .andExpect(status().isCreated());

        ArgumentCaptor<Jwt> captor = ArgumentCaptor.forClass(Jwt.class);
        verify(aiInsightService).generateInsight(captor.capture(), eq(YearMonth.of(2026, 3)));
        assertThat(captor.getValue().getSubject()).isEqualTo(USER_ID.toString());
        assertThat(captor.getValue().getSubject()).isNotEqualTo(spoofedUserId.toString());
    }
}
