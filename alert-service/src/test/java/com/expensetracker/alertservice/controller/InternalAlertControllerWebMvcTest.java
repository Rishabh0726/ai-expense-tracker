package com.expensetracker.alertservice.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expensetracker.alertservice.config.ApplicationConfig;
import com.expensetracker.alertservice.dto.AlertEvaluationRequest;
import com.expensetracker.alertservice.entity.ExpenseCategory;
import com.expensetracker.alertservice.exception.GlobalExceptionHandler;
import com.expensetracker.alertservice.security.CustomAccessDeniedHandler;
import com.expensetracker.alertservice.security.CustomAuthenticationEntryPoint;
import com.expensetracker.alertservice.security.InternalServiceAuthFilter;
import com.expensetracker.alertservice.security.JwtConfig;
import com.expensetracker.alertservice.security.SecurityConfig;
import com.expensetracker.alertservice.security.TestJwtHelper;
import com.expensetracker.alertservice.service.AlertEvaluationService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(controllers = InternalAlertController.class)
@Import({
        SecurityConfig.class,
        JwtConfig.class,
        ApplicationConfig.class,
        CustomAuthenticationEntryPoint.class,
        CustomAccessDeniedHandler.class,
        InternalServiceAuthFilter.class,
        GlobalExceptionHandler.class
})
@TestPropertySource(properties = {
        "jwt.secret=" + TestJwtHelper.TEST_SECRET,
        "jwt.issuer=" + TestJwtHelper.TEST_ISSUER,
        "jwt.audience=" + TestJwtHelper.TEST_AUDIENCE,
        "internal.service-secret=test-internal-secret-for-testing"
})
class InternalAlertControllerWebMvcTest {

    private static final String SERVICE_TOKEN = "test-internal-secret-for-testing";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @MockitoBean
    private AlertEvaluationService alertEvaluationService;

    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
    }

    @Test
    void evaluateAlerts_validServiceToken_returns200() throws Exception {
        AlertEvaluationRequest request = new AlertEvaluationRequest(
                userId,
                ExpenseCategory.FOOD,
                "2026-11",
                new BigDecimal("4200.00"),
                LocalDateTime.of(2026, 11, 28, 10, 15)
        );

        when(alertEvaluationService.evaluateCommittedTotal(
                eq(userId), eq(ExpenseCategory.FOOD), eq("2026-11"), any(), any()))
                .thenReturn(Collections.emptyList());

        mockMvc.perform(post("/internal/alerts/evaluate")
                        .header("X-Service-Token", SERVICE_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isOk());

        verify(alertEvaluationService).evaluateCommittedTotal(
                eq(userId), eq(ExpenseCategory.FOOD), eq("2026-11"), eq(new BigDecimal("4200.00")), any());
    }

    @Test
    void evaluateAlerts_missingServiceToken_returns403() throws Exception {
        AlertEvaluationRequest request = new AlertEvaluationRequest(
                userId,
                ExpenseCategory.FOOD,
                "2026-11",
                new BigDecimal("4200.00"),
                LocalDateTime.of(2026, 11, 28, 10, 15)
        );

        mockMvc.perform(post("/internal/alerts/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    void evaluateAlerts_invalidServiceToken_returns403() throws Exception {
        AlertEvaluationRequest request = new AlertEvaluationRequest(
                userId,
                ExpenseCategory.FOOD,
                "2026-11",
                new BigDecimal("4200.00"),
                LocalDateTime.of(2026, 11, 28, 10, 15)
        );

        mockMvc.perform(post("/internal/alerts/evaluate")
                        .header("X-Service-Token", "wrong-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    void evaluateAlerts_jwtOnlyWithoutServiceToken_returns403() throws Exception {
        String token = TestJwtHelper.generateValidToken(userId);
        AlertEvaluationRequest request = new AlertEvaluationRequest(
                userId,
                ExpenseCategory.FOOD,
                "2026-11",
                new BigDecimal("4200.00"),
                LocalDateTime.of(2026, 11, 28, 10, 15)
        );

        mockMvc.perform(post("/internal/alerts/evaluate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    void evaluateAlerts_invalidPayload_returns400() throws Exception {
        AlertEvaluationRequest request = new AlertEvaluationRequest(
                null,
                ExpenseCategory.FOOD,
                "invalid-month",
                new BigDecimal("-10.00"),
                null
        );

        mockMvc.perform(post("/internal/alerts/evaluate")
                        .header("X-Service-Token", SERVICE_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unmappedEndpoint_defaultDeny_returnsForbiddenOrUnauthorized() throws Exception {
        mockMvc.perform(post("/internal/unknown/route"))
                .andExpect(status().isForbidden());
    }
}
