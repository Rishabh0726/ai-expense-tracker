package com.expensetracker.alertservice.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expensetracker.alertservice.config.ApplicationConfig;
import com.expensetracker.alertservice.dto.BudgetResponse;
import com.expensetracker.alertservice.dto.CreateBudgetRequest;
import com.expensetracker.alertservice.dto.UpdateBudgetRequest;
import com.expensetracker.alertservice.entity.ExpenseCategory;
import com.expensetracker.alertservice.exception.AccessDeniedException;
import com.expensetracker.alertservice.exception.DuplicateResourceException;
import com.expensetracker.alertservice.exception.GlobalExceptionHandler;
import com.expensetracker.alertservice.exception.ResourceNotFoundException;
import com.expensetracker.alertservice.exception.ServiceUnavailableException;
import com.expensetracker.alertservice.security.CustomAccessDeniedHandler;
import com.expensetracker.alertservice.security.CustomAuthenticationEntryPoint;
import com.expensetracker.alertservice.security.InternalServiceAuthFilter;
import com.expensetracker.alertservice.security.JwtConfig;
import com.expensetracker.alertservice.security.SecurityConfig;
import com.expensetracker.alertservice.security.TestJwtHelper;
import com.expensetracker.alertservice.service.BudgetService;
import tools.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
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

@WebMvcTest(controllers = BudgetController.class)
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
class BudgetControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @MockitoBean
    private BudgetService budgetService;

    private UUID userId;
    private String token;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        token = TestJwtHelper.generateValidToken(userId);
    }

    @Test
    void createBudget_validRequest_returns201() throws Exception {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11"
        );
        BudgetResponse response = new BudgetResponse(
                UUID.randomUUID(),
                userId,
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11",
                new BigDecimal("1500.00"),
                new BigDecimal("30.00"),
                LocalDateTime.now(),
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(budgetService.createBudget(eq(userId), any(CreateBudgetRequest.class), any()))
                .thenReturn(response);

        mockMvc.perform(post("/api/budgets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(response.id().toString()))
                .andExpect(jsonPath("$.category").value("FOOD"))
                .andExpect(jsonPath("$.monthlyLimit").value(5000.00))
                .andExpect(jsonPath("$.currentSpent").value(1500.00))
                .andExpect(jsonPath("$.percentageUsed").value(30.00));
    }

    @Test
    void createBudget_duplicateResource_returns409() throws Exception {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11"
        );

        when(budgetService.createBudget(eq(userId), any(CreateBudgetRequest.class), any()))
                .thenThrow(new DuplicateResourceException("Budget already exists for category FOOD and month 2026-11"));

        mockMvc.perform(post("/api/budgets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("Budget already exists for category FOOD and month 2026-11"));
    }

    @Test
    void createBudget_downstreamServiceUnavailable_returns503() throws Exception {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11"
        );

        when(budgetService.createBudget(eq(userId), any(CreateBudgetRequest.class), any()))
                .thenThrow(new ServiceUnavailableException("Downstream Expense Service network failure or timeout"));

        mockMvc.perform(post("/api/budgets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Service Unavailable"));
    }

    @Test
    void createBudget_invalidValidation_returns400() throws Exception {
        CreateBudgetRequest request = new CreateBudgetRequest(
                null,
                new BigDecimal("-5.00"),
                "invalid-month"
        );

        mockMvc.perform(post("/api/budgets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.details").isArray());
    }

    @Test
    void createBudget_unauthenticated_returns401() throws Exception {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11"
        );

        mockMvc.perform(post("/api/budgets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getBudgets_userScoped_returns200() throws Exception {
        BudgetResponse response = new BudgetResponse(
                UUID.randomUUID(),
                userId,
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11",
                new BigDecimal("1500.00"),
                new BigDecimal("30.00"),
                LocalDateTime.now(),
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(budgetService.getBudgets(eq(userId), eq("2026-11"), any()))
                .thenReturn(List.of(response));

        mockMvc.perform(get("/api/budgets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .param("month", "2026-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].category").value("FOOD"))
                .andExpect(jsonPath("$[0].monthlyLimit").value(5000.00));
    }

    @Test
    void updateBudget_validOwner_returns200() throws Exception {
        UUID budgetId = UUID.randomUUID();
        UpdateBudgetRequest request = new UpdateBudgetRequest(new BigDecimal("6000.00"));
        BudgetResponse response = new BudgetResponse(
                budgetId,
                userId,
                ExpenseCategory.FOOD,
                new BigDecimal("6000.00"),
                "2026-11",
                new BigDecimal("1500.00"),
                new BigDecimal("25.00"),
                LocalDateTime.now(),
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(budgetService.updateBudget(eq(userId), eq(budgetId), any(UpdateBudgetRequest.class), any()))
                .thenReturn(response);

        mockMvc.perform(put("/api/budgets/{id}", budgetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(budgetId.toString()))
                .andExpect(jsonPath("$.monthlyLimit").value(6000.00));
    }

    @Test
    void updateBudget_crossUserAccess_returns403() throws Exception {
        UUID budgetId = UUID.randomUUID();
        UpdateBudgetRequest request = new UpdateBudgetRequest(new BigDecimal("6000.00"));

        when(budgetService.updateBudget(eq(userId), eq(budgetId), any(UpdateBudgetRequest.class), any()))
                .thenThrow(new AccessDeniedException("User does not own budget with id: " + budgetId));

        mockMvc.perform(put("/api/budgets/{id}", budgetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    @Test
    void updateBudget_notFound_returns404() throws Exception {
        UUID budgetId = UUID.randomUUID();
        UpdateBudgetRequest request = new UpdateBudgetRequest(new BigDecimal("6000.00"));

        when(budgetService.updateBudget(eq(userId), eq(budgetId), any(UpdateBudgetRequest.class), any()))
                .thenThrow(new ResourceNotFoundException("Budget not found with id: " + budgetId));

        mockMvc.perform(put("/api/budgets/{id}", budgetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));
    }

    @Test
    void deleteBudget_validOwner_returns204() throws Exception {
        UUID budgetId = UUID.randomUUID();
        doNothing().when(budgetService).deleteBudget(userId, budgetId);

        mockMvc.perform(delete("/api/budgets/{id}", budgetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());
    }

    @Test
    void deleteBudget_crossUserAccess_returns403() throws Exception {
        UUID budgetId = UUID.randomUUID();
        doThrow(new AccessDeniedException("User does not own budget with id: " + budgetId))
                .when(budgetService).deleteBudget(userId, budgetId);

        mockMvc.perform(delete("/api/budgets/{id}", budgetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void deleteBudget_notFound_returns404() throws Exception {
        UUID budgetId = UUID.randomUUID();
        doThrow(new ResourceNotFoundException("Budget not found with id: " + budgetId))
                .when(budgetService).deleteBudget(userId, budgetId);

        mockMvc.perform(delete("/api/budgets/{id}", budgetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void accessWithSpoofedIdentityHeader_usesJwtIdentity() throws Exception {
        UUID spoofedId = UUID.randomUUID();
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11"
        );
        BudgetResponse response = new BudgetResponse(
                UUID.randomUUID(),
                userId,
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11",
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                LocalDateTime.now(),
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(budgetService.createBudget(eq(userId), any(CreateBudgetRequest.class), any()))
                .thenReturn(response);

        mockMvc.perform(post("/api/budgets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("X-User-Id", spoofedId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(userId.toString()));
    }
}
