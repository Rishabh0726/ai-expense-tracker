package com.expensetracker.expenseservice.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expensetracker.expenseservice.config.SecurityConfig;
import com.expensetracker.expenseservice.dto.ExpenseRequest;
import com.expensetracker.expenseservice.dto.ExpenseResponse;
import com.expensetracker.expenseservice.dto.PagedExpenseResponse;
import com.expensetracker.expenseservice.entity.ExpenseCategory;
import com.expensetracker.expenseservice.exception.GlobalExceptionHandler;
import com.expensetracker.expenseservice.exception.InvalidRequestException;
import com.expensetracker.expenseservice.exception.ResourceNotFoundException;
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
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = ExpenseController.class)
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
class ExpenseControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ExpenseService expenseService;

    // ==========================================
    // 1. Expense Creation & Request Validation
    // ==========================================

    @Test
    void createExpense_validPayload_returns201() throws Exception {
        UUID authenticatedUserId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(authenticatedUserId);
        UUID expenseId = UUID.randomUUID();

        when(expenseService.createExpense(eq(authenticatedUserId), any(ExpenseRequest.class))).thenReturn(
                new ExpenseResponse(
                        expenseId,
                        authenticatedUserId,
                        "Dinner with client",
                        new BigDecimal("1250.00"),
                        ExpenseCategory.FOOD,
                        "Business meal",
                        LocalDate.of(2026, 11, 28),
                        LocalDateTime.of(2026, 11, 28, 20, 0),
                        LocalDateTime.of(2026, 11, 28, 20, 0)
                )
        );

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Dinner with client",
                                  "amount": 1250.00,
                                  "category": "FOOD",
                                  "description": "Business meal",
                                  "expenseDate": "2026-11-28"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(expenseId.toString()))
                .andExpect(jsonPath("$.userId").value(authenticatedUserId.toString()))
                .andExpect(jsonPath("$.title").value("Dinner with client"))
                .andExpect(jsonPath("$.amount").value(1250.00))
                .andExpect(jsonPath("$.category").value("FOOD"));
    }

    @Test
    void createExpense_clientSuppliedUserIdInBody_cannotOverrideAuthenticatedIdentity() throws Exception {
        UUID authenticatedUserId = UUID.randomUUID();
        UUID arbitraryUserId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(authenticatedUserId);

        when(expenseService.createExpense(eq(authenticatedUserId), any(ExpenseRequest.class))).thenReturn(
                new ExpenseResponse(
                        UUID.randomUUID(),
                        authenticatedUserId,
                        "Office Supplies",
                        new BigDecimal("200.00"),
                        ExpenseCategory.SHOPPING,
                        null,
                        LocalDate.of(2026, 11, 28),
                        LocalDateTime.now(),
                        LocalDateTime.now()
                )
        );

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                                {
                                  "userId": "%s",
                                  "title": "Office Supplies",
                                  "amount": 200.00,
                                  "category": "SHOPPING",
                                  "expenseDate": "2026-11-28"
                                }
                                """, arbitraryUserId)))
                .andExpect(status().isCreated());

        ArgumentCaptor<UUID> userIdCaptor = ArgumentCaptor.forClass(UUID.class);
        verify(expenseService).createExpense(userIdCaptor.capture(), any(ExpenseRequest.class));
        org.assertj.core.api.Assertions.assertThat(userIdCaptor.getValue()).isEqualTo(authenticatedUserId);
        org.assertj.core.api.Assertions.assertThat(userIdCaptor.getValue()).isNotEqualTo(arbitraryUserId);
    }

    @Test
    void createExpense_blankTitle_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(UUID.randomUUID());

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "   ",
                                  "amount": 100.00,
                                  "category": "FOOD",
                                  "expenseDate": "2026-11-28"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.details").isArray());
    }

    @Test
    void createExpense_zeroOrNegativeAmount_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(UUID.randomUUID());

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Coffee",
                                  "amount": 0.00,
                                  "category": "FOOD",
                                  "expenseDate": "2026-11-28"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void createExpense_excessiveDecimalPrecision_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(UUID.randomUUID());

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Coffee",
                                  "amount": 150.125,
                                  "category": "FOOD",
                                  "expenseDate": "2026-11-28"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void createExpense_invalidCategory_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(UUID.randomUUID());

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Subscription",
                                  "amount": 500.00,
                                  "category": "NON_EXISTENT_CATEGORY",
                                  "expenseDate": "2026-11-28"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void createExpense_missingRequiredExpenseDate_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(UUID.randomUUID());

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Lunch",
                                  "amount": 120.00,
                                  "category": "FOOD"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    // ==========================================
    // 2. Authentication & JWT Validation
    // ==========================================

    @Test
    void getExpenses_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/expenses"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.path").value("/api/expenses"));
    }

    @Test
    void getExpenses_tamperedJwt_returns401() throws Exception {
        String token = TestJwtHelper.generateValidToken(UUID.randomUUID()) + "tampered";

        mockMvc.perform(get("/api/expenses")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void getExpenses_expiredJwt_returns401() throws Exception {
        String token = TestJwtHelper.generateExpiredToken(UUID.randomUUID());

        mockMvc.perform(get("/api/expenses")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void getExpenses_untrustedIssuer_returns401() throws Exception {
        String token = TestJwtHelper.generateTokenWithInvalidIssuer(UUID.randomUUID());

        mockMvc.perform(get("/api/expenses")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void getExpenses_invalidAudience_returns401() throws Exception {
        String token = TestJwtHelper.generateTokenWithInvalidAudience(UUID.randomUUID());

        mockMvc.perform(get("/api/expenses")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void getExpenses_nonUuidSubject_returns401() throws Exception {
        String token = TestJwtHelper.generateTokenWithInvalidSubject("not-a-valid-uuid");

        mockMvc.perform(get("/api/expenses")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    // ==========================================
    // 3. Retrieval, Filtering & Pagination
    // ==========================================

    @Test
    void getExpenses_validJwt_returns200() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(userId);

        when(expenseService.getExpenses(userId, 0, 20)).thenReturn(
                new PagedExpenseResponse(List.of(), 0, 0, 0)
        );

        mockMvc.perform(get("/api/expenses")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void getExpenses_invalidPaginationParameters_returns400() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(userId);

        when(expenseService.getExpenses(userId, -1, 20))
                .thenThrow(new InvalidRequestException("Invalid pagination parameters: page >= 0 and 1 <= size <= 100"));

        mockMvc.perform(get("/api/expenses?page=-1&size=20")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid pagination parameters: page >= 0 and 1 <= size <= 100"));
    }

    @Test
    void getExpenseById_existingOwnedExpense_returns200() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(userId);

        when(expenseService.getExpenseById(userId, expenseId)).thenReturn(
                new ExpenseResponse(
                        expenseId,
                        userId,
                        "Groceries",
                        new BigDecimal("250.00"),
                        ExpenseCategory.FOOD,
                        null,
                        LocalDate.of(2026, 11, 20),
                        LocalDateTime.now(),
                        LocalDateTime.now()
                )
        );

        mockMvc.perform(get("/api/expenses/" + expenseId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(expenseId.toString()))
                .andExpect(jsonPath("$.title").value("Groceries"));
    }

    @Test
    void getExpenseById_nonOwnedOrMissing_returns404() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(userId);

        when(expenseService.getExpenseById(userId, missingId))
                .thenThrow(new ResourceNotFoundException("Expense not found"));

        mockMvc.perform(get("/api/expenses/" + missingId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Expense not found"));
    }

    @Test
    void getExpenseById_invalidUuid_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(UUID.randomUUID());

        mockMvc.perform(get("/api/expenses/not-a-valid-uuid")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    // ==========================================
    // 4. Update & Deletion
    // ==========================================

    @Test
    void updateExpense_validJwtAndPayload_returns200() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(userId);

        when(expenseService.updateExpense(eq(userId), eq(expenseId), any(ExpenseRequest.class))).thenReturn(
                new ExpenseResponse(
                        expenseId,
                        userId,
                        "Updated title",
                        new BigDecimal("300.00"),
                        ExpenseCategory.BILLS,
                        "Updated desc",
                        LocalDate.of(2026, 11, 25),
                        LocalDateTime.now(),
                        LocalDateTime.now()
                )
        );

        mockMvc.perform(put("/api/expenses/" + expenseId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Updated title",
                                  "amount": 300.00,
                                  "category": "BILLS",
                                  "description": "Updated desc",
                                  "expenseDate": "2026-11-25"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Updated title"))
                .andExpect(jsonPath("$.amount").value(300.00));
    }

    @Test
    void updateExpense_nonOwnedOrMissing_returns404() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(userId);

        when(expenseService.updateExpense(eq(userId), eq(missingId), any(ExpenseRequest.class)))
                .thenThrow(new ResourceNotFoundException("Expense not found"));

        mockMvc.perform(put("/api/expenses/" + missingId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Updated title",
                                  "amount": 300.00,
                                  "category": "BILLS",
                                  "expenseDate": "2026-11-25"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void deleteExpense_validJwtAndOwned_returns204() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(userId);

        mockMvc.perform(delete("/api/expenses/" + expenseId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        verify(expenseService).deleteExpense(userId, expenseId);
    }

    @Test
    void deleteExpense_nonOwnedOrMissing_returns404() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(userId);

        org.mockito.Mockito.doThrow(new ResourceNotFoundException("Expense not found"))
                .when(expenseService).deleteExpense(userId, missingId);

        mockMvc.perform(delete("/api/expenses/" + missingId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    // ==========================================
    // 5. Category & Monthly Query Endpoints
    // ==========================================

    @Test
    void getExpensesByCategory_validCategory_returns200() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(userId);

        when(expenseService.getExpensesByCategory(userId, ExpenseCategory.TRANSPORT))
                .thenReturn(List.of());

        mockMvc.perform(get("/api/expenses/category/TRANSPORT")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void getExpensesByCategory_invalidCategory_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(UUID.randomUUID());

        mockMvc.perform(get("/api/expenses/category/NOT_A_VALID_CATEGORY")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void getExpensesByMonth_validMonth_returns200() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(userId);

        when(expenseService.getExpensesByMonth(userId, "2026-11"))
                .thenReturn(List.of());

        mockMvc.perform(get("/api/expenses/monthly?month=2026-11")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void getExpensesByMonth_invalidMonth_returns400() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = TestJwtHelper.generateValidToken(userId);

        when(expenseService.getExpensesByMonth(userId, "2026-13"))
                .thenThrow(new InvalidRequestException("Invalid month value: 2026-13"));

        mockMvc.perform(get("/api/expenses/monthly?month=2026-13")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid month value: 2026-13"));
    }

    @Test
    void getExpensesByMonth_missingMonthParam_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(UUID.randomUUID());

        mockMvc.perform(get("/api/expenses/monthly")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }
}
