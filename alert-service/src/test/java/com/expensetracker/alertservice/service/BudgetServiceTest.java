package com.expensetracker.alertservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expensetracker.alertservice.client.ExpenseServiceClient;
import com.expensetracker.alertservice.dto.BudgetResponse;
import com.expensetracker.alertservice.dto.CategoryTotalResponse;
import com.expensetracker.alertservice.dto.CreateBudgetRequest;
import com.expensetracker.alertservice.dto.UpdateBudgetRequest;
import com.expensetracker.alertservice.entity.Budget;
import com.expensetracker.alertservice.entity.ExpenseCategory;
import com.expensetracker.alertservice.exception.AccessDeniedException;
import com.expensetracker.alertservice.exception.DuplicateResourceException;
import com.expensetracker.alertservice.exception.InvalidRequestException;
import com.expensetracker.alertservice.exception.ResourceNotFoundException;
import com.expensetracker.alertservice.exception.ServiceUnavailableException;
import com.expensetracker.alertservice.repository.BudgetRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.jwt.Jwt;

@ExtendWith(MockitoExtension.class)
class BudgetServiceTest {

    @Mock
    private BudgetRepository budgetRepository;

    @Mock
    private ExpenseServiceClient expenseServiceClient;

    @Mock
    private AlertEvaluationService alertEvaluationService;

    private Clock clock;
    private BudgetService budgetService;
    private UUID userId;
    private Jwt jwt;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-11-20T10:00:00Z"), ZoneId.of("UTC"));
        BudgetPersistenceService budgetPersistenceService = new BudgetPersistenceService(budgetRepository, alertEvaluationService, clock);
        budgetService = new BudgetService(budgetRepository, expenseServiceClient, budgetPersistenceService, alertEvaluationService, clock);
        userId = UUID.randomUUID();
        jwt = new Jwt(
                "token",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "HS256"),
                Map.of("sub", userId.toString(), "iss", "ai-expense-tracker")
        );
    }

    @Test
    void createBudget_validRequest_createsBudgetAndEvaluatesInitialAlerts() {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11"
        );

        when(budgetRepository.existsByUserIdAndCategoryAndMonth(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(false);

        CategoryTotalResponse totalResponse = new CategoryTotalResponse(
                userId,
                ExpenseCategory.FOOD,
                "2026-11",
                new BigDecimal("2500.00"),
                LocalDateTime.of(2026, 11, 20, 10, 0)
        );
        when(expenseServiceClient.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .thenReturn(totalResponse);

        when(budgetRepository.save(any(Budget.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        when(alertEvaluationService.evaluateBudgetById(any(), eq(new BigDecimal("2500.00")), any(), eq(true)))
                .thenReturn(Collections.emptyList());

        BudgetResponse response = budgetService.createBudget(userId, request, jwt);

        assertThat(response).isNotNull();
        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(response.monthlyLimit()).isEqualByComparingTo("5000.00");
        assertThat(response.month()).isEqualTo("2026-11");
        assertThat(response.currentSpent()).isEqualByComparingTo("2500.00");
        assertThat(response.percentageUsed()).isEqualByComparingTo("50.00");
        assertThat(response.lastEvaluatedAt()).isEqualTo(LocalDateTime.of(2026, 11, 20, 10, 0));

        verify(alertEvaluationService).evaluateBudgetById(any(), eq(new BigDecimal("2500.00")), any(), eq(true));
    }

    @Test
    void createBudget_alreadyExistsInRepo_throwsDuplicateResourceException() {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11"
        );

        when(budgetRepository.existsByUserIdAndCategoryAndMonth(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(true);

        assertThatThrownBy(() -> budgetService.createBudget(userId, request, jwt))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already exists");

        verify(expenseServiceClient, never()).getCategoryTotal(any(), any(), any(), any());
    }

    @Test
    void createBudget_downstreamExpenseFailure_doesNotCreateBudget() {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11"
        );

        when(budgetRepository.existsByUserIdAndCategoryAndMonth(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(false);

        // Downstream fails BEFORE saveNewBudgetWithInitialAlerts is called
        when(expenseServiceClient.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .thenThrow(new ServiceUnavailableException("Downstream Expense Service unavailable"));

        assertThatThrownBy(() -> budgetService.createBudget(userId, request, jwt))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("Expense Service unavailable");

        verify(budgetRepository, never()).save(any());
        verify(alertEvaluationService, never()).evaluateBudgetById(any(), any(), any(), any(Boolean.class));
    }

    @Test
    void createBudget_dataIntegrityViolationOnSave_throwsDuplicateResourceException() {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11"
        );

        when(budgetRepository.existsByUserIdAndCategoryAndMonth(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(false);

        CategoryTotalResponse totalResponse = new CategoryTotalResponse(
                userId, ExpenseCategory.FOOD, "2026-11", new BigDecimal("1000.00"), LocalDateTime.now());
        when(expenseServiceClient.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .thenReturn(totalResponse);

        when(budgetRepository.save(any(Budget.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry 'xxx' for key 'uk_budgets_user_category_month'"));

        assertThatThrownBy(() -> budgetService.createBudget(userId, request, jwt))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void createBudget_unrelatedDataIntegrityViolation_propagatesException() {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11"
        );

        when(budgetRepository.existsByUserIdAndCategoryAndMonth(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(false);

        CategoryTotalResponse totalResponse = new CategoryTotalResponse(
                userId, ExpenseCategory.FOOD, "2026-11", new BigDecimal("1000.00"), LocalDateTime.now());
        when(expenseServiceClient.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .thenReturn(totalResponse);

        when(budgetRepository.save(any(Budget.class)))
                .thenThrow(new DataIntegrityViolationException("Check constraint violation: chk_budgets_monthly_limit"));

        assertThatThrownBy(() -> budgetService.createBudget(userId, request, jwt))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_budgets_monthly_limit");
    }

    @Test
    void createBudget_invalidMonthFormat_throwsInvalidRequestException() {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-13"
        );

        assertThatThrownBy(() -> budgetService.createBudget(userId, request, jwt))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("YYYY-MM format");
    }

    @Test
    void createBudget_negativeOrZeroLimit_throwsInvalidRequestException() {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("0.00"),
                "2026-11"
        );

        assertThatThrownBy(() -> budgetService.createBudget(userId, request, jwt))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("greater than zero");
    }

    @Test
    void createBudget_excessDecimalPrecision_throwsInvalidRequestException() {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("100.555"),
                "2026-11"
        );

        assertThatThrownBy(() -> budgetService.createBudget(userId, request, jwt))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("more than 2 decimal places");
    }

    @Test
    void getBudgets_userScoped_reconcilesAlertsAndReturnsBudgets() {
        Budget b1 = new Budget(UUID.randomUUID(), userId, ExpenseCategory.FOOD, new BigDecimal("5000.00"), "2026-11", LocalDateTime.now());
        Budget b2 = new Budget(UUID.randomUUID(), userId, ExpenseCategory.TRANSPORT, new BigDecimal("2000.00"), "2026-11", LocalDateTime.now());

        when(budgetRepository.findAllByUserIdOrderByCreatedAtDescIdDesc(userId.toString()))
                .thenReturn(List.of(b1, b2));

        when(expenseServiceClient.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .thenReturn(new CategoryTotalResponse(userId, ExpenseCategory.FOOD, "2026-11", new BigDecimal("1000.00"), LocalDateTime.now()));
        when(expenseServiceClient.getCategoryTotal(userId, ExpenseCategory.TRANSPORT, "2026-11", jwt))
                .thenReturn(new CategoryTotalResponse(userId, ExpenseCategory.TRANSPORT, "2026-11", new BigDecimal("500.00"), LocalDateTime.now()));

        List<BudgetResponse> responses = budgetService.getBudgets(userId, null, jwt);

        assertThat(responses).hasSize(2);
        assertThat(responses.get(0).category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(responses.get(0).currentSpent()).isEqualByComparingTo("1000.00");
        assertThat(responses.get(0).percentageUsed()).isEqualByComparingTo("20.00");
        assertThat(responses.get(1).category()).isEqualTo(ExpenseCategory.TRANSPORT);
        assertThat(responses.get(1).currentSpent()).isEqualByComparingTo("500.00");
        assertThat(responses.get(1).percentageUsed()).isEqualByComparingTo("25.00");

        verify(alertEvaluationService).evaluateBudgetById(eq(b1.getId()), eq(new BigDecimal("1000.00")), any(), eq(false));
        verify(alertEvaluationService).evaluateBudgetById(eq(b2.getId()), eq(new BigDecimal("500.00")), any(), eq(false));
    }

    @Test
    void getBudgets_monthFiltered_filtersQuery() {
        Budget b1 = new Budget(UUID.randomUUID(), userId, ExpenseCategory.FOOD, new BigDecimal("5000.00"), "2026-11", LocalDateTime.now());

        when(budgetRepository.findAllByUserIdAndMonthOrderByCreatedAtDescIdDesc(userId.toString(), "2026-11"))
                .thenReturn(List.of(b1));
        when(expenseServiceClient.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .thenReturn(new CategoryTotalResponse(userId, ExpenseCategory.FOOD, "2026-11", new BigDecimal("1000.00"), LocalDateTime.now()));

        List<BudgetResponse> responses = budgetService.getBudgets(userId, "2026-11", jwt);

        assertThat(responses).hasSize(1);
        verify(budgetRepository).findAllByUserIdAndMonthOrderByCreatedAtDescIdDesc(userId.toString(), "2026-11");
    }

    @Test
    void updateBudget_validOwner_updatesLimitAndReevaluatesThresholds() {
        UUID budgetId = UUID.randomUUID();
        Budget budget = new Budget(budgetId, userId, ExpenseCategory.FOOD, new BigDecimal("5000.00"), "2026-11", LocalDateTime.now());

        when(budgetRepository.findById(budgetId.toString()))
                .thenReturn(Optional.of(budget));
        when(budgetRepository.findByIdForUpdate(budgetId.toString()))
                .thenReturn(Optional.of(budget));
        when(budgetRepository.save(any(Budget.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        CategoryTotalResponse totalResponse = new CategoryTotalResponse(
                userId,
                ExpenseCategory.FOOD,
                "2026-11",
                new BigDecimal("4500.00"),
                LocalDateTime.of(2026, 11, 20, 11, 0)
        );
        when(expenseServiceClient.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .thenReturn(totalResponse);

        UpdateBudgetRequest updateReq = new UpdateBudgetRequest(new BigDecimal("4000.00"));
        BudgetResponse response = budgetService.updateBudget(userId, budgetId, updateReq, jwt);

        assertThat(response).isNotNull();
        assertThat(response.monthlyLimit()).isEqualByComparingTo("4000.00");
        assertThat(response.currentSpent()).isEqualByComparingTo("4500.00");
        assertThat(response.percentageUsed()).isEqualByComparingTo("112.50");

        verify(alertEvaluationService).evaluateBudgetById(eq(budgetId), eq(new BigDecimal("4500.00")), any(), eq(true));
    }

    @Test
    void updateBudget_downstreamFailure_doesNotModifyBudget() {
        UUID budgetId = UUID.randomUUID();
        Budget budget = new Budget(budgetId, userId, ExpenseCategory.FOOD, new BigDecimal("5000.00"), "2026-11", LocalDateTime.now());

        when(budgetRepository.findById(budgetId.toString()))
                .thenReturn(Optional.of(budget));

        when(expenseServiceClient.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .thenThrow(new ServiceUnavailableException("Expense service unavailable"));

        UpdateBudgetRequest updateReq = new UpdateBudgetRequest(new BigDecimal("6000.00"));
        assertThatThrownBy(() -> budgetService.updateBudget(userId, budgetId, updateReq, jwt))
                .isInstanceOf(ServiceUnavailableException.class);

        verify(budgetRepository, never()).findByIdForUpdate(any());
        verify(budgetRepository, never()).save(any());
        assertThat(budget.getMonthlyLimit()).isEqualByComparingTo("5000.00");
    }

    @Test
    void updateBudget_crossUserAccess_throwsAccessDeniedException() {
        UUID budgetId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        Budget budget = new Budget(budgetId, otherUserId, ExpenseCategory.FOOD, new BigDecimal("5000.00"), "2026-11", LocalDateTime.now());

        when(budgetRepository.findById(budgetId.toString()))
                .thenReturn(Optional.of(budget));

        UpdateBudgetRequest updateReq = new UpdateBudgetRequest(new BigDecimal("6000.00"));
        assertThatThrownBy(() -> budgetService.updateBudget(userId, budgetId, updateReq, jwt))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("does not own budget");

        verify(expenseServiceClient, never()).getCategoryTotal(any(), any(), any(), any());
    }

    @Test
    void updateBudget_nonexistentBudget_throwsResourceNotFoundException() {
        UUID budgetId = UUID.randomUUID();
        when(budgetRepository.findById(budgetId.toString()))
                .thenReturn(Optional.empty());

        UpdateBudgetRequest updateReq = new UpdateBudgetRequest(new BigDecimal("6000.00"));
        assertThatThrownBy(() -> budgetService.updateBudget(userId, budgetId, updateReq, jwt))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("not found");
    }

    @Test
    void deleteBudget_validOwner_deletesBudget() {
        UUID budgetId = UUID.randomUUID();
        Budget budget = new Budget(budgetId, userId, ExpenseCategory.FOOD, new BigDecimal("5000.00"), "2026-11", LocalDateTime.now());

        when(budgetRepository.findByIdForUpdate(budgetId.toString()))
                .thenReturn(Optional.of(budget));

        budgetService.deleteBudget(userId, budgetId);

        verify(budgetRepository).delete(budget);
    }

    @Test
    void deleteBudget_crossUserAccess_throwsAccessDeniedException() {
        UUID budgetId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        Budget budget = new Budget(budgetId, otherUserId, ExpenseCategory.FOOD, new BigDecimal("5000.00"), "2026-11", LocalDateTime.now());

        when(budgetRepository.findByIdForUpdate(budgetId.toString()))
                .thenReturn(Optional.of(budget));

        assertThatThrownBy(() -> budgetService.deleteBudget(userId, budgetId))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("does not own budget");

        verify(budgetRepository, never()).delete(any());
    }

    @Test
    void deleteBudget_nonexistentBudget_throwsResourceNotFoundException() {
        UUID budgetId = UUID.randomUUID();
        when(budgetRepository.findByIdForUpdate(budgetId.toString()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> budgetService.deleteBudget(userId, budgetId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("not found");
    }
}
