package com.expensetracker.expenseservice.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expensetracker.expenseservice.config.SecurityConfig;
import com.expensetracker.expenseservice.dto.CategoryTotalResponse;
import com.expensetracker.expenseservice.dto.ExpenseResponse;
import com.expensetracker.expenseservice.entity.ExpenseCategory;
import com.expensetracker.expenseservice.exception.GlobalExceptionHandler;
import com.expensetracker.expenseservice.security.InternalServiceAuthFilter;
import com.expensetracker.expenseservice.security.JwtConfig;
import com.expensetracker.expenseservice.security.RestAccessDeniedHandler;
import com.expensetracker.expenseservice.security.RestAuthenticationEntryPoint;
import com.expensetracker.expenseservice.security.TestJwtHelper;
import com.expensetracker.expenseservice.service.ExpenseService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = InternalExpenseController.class)
@Import({
        SecurityConfig.class,
        JwtConfig.class,
        InternalServiceAuthFilter.class,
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
class InternalExpenseControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ExpenseService expenseService;

    // ==========================================
    // 1. Dual-Credential Security Verification
    // ==========================================

    @Test
    void getInternalExpenses_withoutAnyCredentials_returns403() throws Exception {
        mockMvc.perform(get("/internal/expenses/user"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Valid internal service credential is required"));
    }

    @Test
    void getInternalExpenses_withInvalidServiceToken_returns403() throws Exception {
        mockMvc.perform(get("/internal/expenses/user")
                        .header(InternalServiceAuthFilter.SERVICE_TOKEN_HEADER, "wrong-secret-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Valid internal service credential is required"));
    }

    @Test
    void getInternalExpenses_withValidJwtOnly_missingServiceToken_returns403() throws Exception {
        String token = TestJwtHelper.generateValidToken(UUID.randomUUID());

        mockMvc.perform(get("/internal/expenses/user")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void getInternalExpenses_withValidServiceTokenOnly_missingJwt_returns401() throws Exception {
        mockMvc.perform(get("/internal/expenses/user")
                        .header(InternalServiceAuthFilter.SERVICE_TOKEN_HEADER, TestJwtHelper.TEST_INTERNAL_SECRET))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void getInternalExpenses_withValidServiceTokenAndInvalidJwt_returns401() throws Exception {
        String tamperedToken = TestJwtHelper.generateValidToken(UUID.randomUUID()) + "-tampered";

        mockMvc.perform(get("/internal/expenses/user")
                        .header(InternalServiceAuthFilter.SERVICE_TOKEN_HEADER, TestJwtHelper.TEST_INTERNAL_SECRET)
                        .header("Authorization", "Bearer " + tamperedToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    // ==========================================
    // 2. GET /internal/expenses/user Execution
    // ==========================================

    @Test
    void getInternalExpenses_withBothValidCredentials_returns200AndDerivesUserFromJwt() throws Exception {
        UUID authenticatedUserId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(authenticatedUserId);
        UUID expenseId = UUID.randomUUID();

        when(expenseService.getInternalUserExpenses(authenticatedUserId, "2026-11")).thenReturn(
                List.of(new ExpenseResponse(
                        expenseId,
                        authenticatedUserId,
                        "Team lunch",
                        new BigDecimal("450.00"),
                        ExpenseCategory.FOOD,
                        null,
                        LocalDate.of(2026, 11, 20),
                        LocalDateTime.now(),
                        LocalDateTime.now()
                ))
        );

        mockMvc.perform(get("/internal/expenses/user?month=2026-11")
                        .header(InternalServiceAuthFilter.SERVICE_TOKEN_HEADER, TestJwtHelper.TEST_INTERNAL_SECRET)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].id").value(expenseId.toString()))
                .andExpect(jsonPath("$[0].userId").value(authenticatedUserId.toString()))
                .andExpect(jsonPath("$[0].title").value("Team lunch"))
                .andExpect(jsonPath("$[0].amount").value(450.00));

        verify(expenseService).getInternalUserExpenses(authenticatedUserId, "2026-11");
    }

    @Test
    void getInternalExpenses_withoutMonthParam_callsServiceWithNullMonth() throws Exception {
        UUID authenticatedUserId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(authenticatedUserId);

        when(expenseService.getInternalUserExpenses(authenticatedUserId, null)).thenReturn(List.of());

        mockMvc.perform(get("/internal/expenses/user")
                        .header(InternalServiceAuthFilter.SERVICE_TOKEN_HEADER, TestJwtHelper.TEST_INTERNAL_SECRET)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        verify(expenseService).getInternalUserExpenses(authenticatedUserId, null);
    }

    // ==========================================
    // 3. GET /internal/expenses/category-total
    // ==========================================

    @Test
    void getCategoryTotal_withBothValidCredentials_returns200AndPreservesExactBigDecimal() throws Exception {
        UUID authenticatedUserId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(authenticatedUserId);

        when(expenseService.getCategoryTotal(authenticatedUserId, ExpenseCategory.FOOD, "2026-11")).thenReturn(
                new CategoryTotalResponse(
                        authenticatedUserId,
                        ExpenseCategory.FOOD,
                        "2026-11",
                        new BigDecimal("3500.50"),
                        LocalDateTime.of(2026, 11, 28, 10, 0)
                )
        );

        mockMvc.perform(get("/internal/expenses/category-total?category=FOOD&month=2026-11")
                        .header(InternalServiceAuthFilter.SERVICE_TOKEN_HEADER, TestJwtHelper.TEST_INTERNAL_SECRET)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(authenticatedUserId.toString()))
                .andExpect(jsonPath("$.category").value("FOOD"))
                .andExpect(jsonPath("$.month").value("2026-11"))
                .andExpect(jsonPath("$.totalSpent").value(3500.50));

        verify(expenseService).getCategoryTotal(authenticatedUserId, ExpenseCategory.FOOD, "2026-11");
    }

    @Test
    void getCategoryTotal_matchingOptionalUserIdParam_returns200() throws Exception {
        UUID authenticatedUserId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(authenticatedUserId);

        when(expenseService.getCategoryTotal(authenticatedUserId, ExpenseCategory.TRANSPORT, "2026-11")).thenReturn(
                new CategoryTotalResponse(
                        authenticatedUserId,
                        ExpenseCategory.TRANSPORT,
                        "2026-11",
                        new BigDecimal("1200.00"),
                        LocalDateTime.now()
                )
        );

        mockMvc.perform(get("/internal/expenses/category-total?category=TRANSPORT&month=2026-11&userId=" + authenticatedUserId)
                        .header(InternalServiceAuthFilter.SERVICE_TOKEN_HEADER, TestJwtHelper.TEST_INTERNAL_SECRET)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("TRANSPORT"))
                .andExpect(jsonPath("$.totalSpent").value(1200.00));

        verify(expenseService).getCategoryTotal(authenticatedUserId, ExpenseCategory.TRANSPORT, "2026-11");
    }

    @Test
    void getCategoryTotal_mismatchedUserIdParam_returns403Forbidden() throws Exception {
        UUID authenticatedUserId = UUID.randomUUID();
        UUID differentUserId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(authenticatedUserId);

        mockMvc.perform(get("/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + differentUserId)
                        .header(InternalServiceAuthFilter.SERVICE_TOKEN_HEADER, TestJwtHelper.TEST_INTERNAL_SECRET)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        verify(expenseService, never()).getCategoryTotal(any(), any(), any());
    }

    @Test
    void getCategoryTotal_missingRequiredParameters_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(UUID.randomUUID());

        mockMvc.perform(get("/internal/expenses/category-total")
                        .header(InternalServiceAuthFilter.SERVICE_TOKEN_HEADER, TestJwtHelper.TEST_INTERNAL_SECRET)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void getCategoryTotal_invalidCategory_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(UUID.randomUUID());

        mockMvc.perform(get("/internal/expenses/category-total?category=INVALID_CAT&month=2026-11")
                        .header(InternalServiceAuthFilter.SERVICE_TOKEN_HEADER, TestJwtHelper.TEST_INTERNAL_SECRET)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }
}
