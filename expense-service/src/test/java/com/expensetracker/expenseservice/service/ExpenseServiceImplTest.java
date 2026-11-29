package com.expensetracker.expenseservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expensetracker.expenseservice.client.AlertServiceClient;
import com.expensetracker.expenseservice.dto.AlertEvaluationRequest;
import com.expensetracker.expenseservice.dto.CategoryTotalResponse;
import com.expensetracker.expenseservice.dto.ExpenseRequest;
import com.expensetracker.expenseservice.dto.ExpenseResponse;
import com.expensetracker.expenseservice.dto.PagedExpenseResponse;
import com.expensetracker.expenseservice.entity.Expense;
import com.expensetracker.expenseservice.entity.ExpenseCategory;
import com.expensetracker.expenseservice.exception.InvalidRequestException;
import com.expensetracker.expenseservice.exception.ResourceNotFoundException;
import com.expensetracker.expenseservice.mapper.ExpenseMapper;
import com.expensetracker.expenseservice.repository.ExpenseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class ExpenseServiceImplTest {

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private AlertServiceClient alertServiceClient;

    private ExpenseMapper expenseMapper;
    private ExpensePersistenceService persistenceService;
    private ExpenseServiceImpl expenseService;

    @BeforeEach
    void setUp() {
        expenseMapper = new ExpenseMapper();
        persistenceService = new ExpensePersistenceService(expenseRepository, expenseMapper);
        expenseService = new ExpenseServiceImpl(expenseRepository, persistenceService, alertServiceClient, expenseMapper);
    }

    // ==========================================
    // 1. Expense CRUD & Owner Assignment
    // ==========================================

    @Test
    void createExpense_validRequest_persistsWithAuthenticatedOwnerAndNotifiesAlerts() {
        UUID userId = UUID.randomUUID();
        ExpenseRequest request = new ExpenseRequest(
                "  Dinner at restaurant  ",
                new BigDecimal("450.50"),
                ExpenseCategory.FOOD,
                "Office team dinner",
                LocalDate.of(2026, 11, 28)
        );

        UUID generatedId = UUID.randomUUID();
        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> {
            Expense e = inv.getArgument(0);
            e.setId(generatedId);
            e.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));
            e.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
            return e;
        });
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(
                eq(userId), eq(ExpenseCategory.FOOD), eq(LocalDate.of(2026, 11, 1)), eq(LocalDate.of(2026, 12, 1))))
                .thenReturn(new BigDecimal("450.50"));

        ExpenseResponse response = expenseService.createExpense(userId, request);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).saveAndFlush(captor.capture());
        Expense captured = captor.getValue();

        assertThat(captured.getUserId()).isEqualTo(userId);
        assertThat(captured.getTitle()).isEqualTo("Dinner at restaurant");
        assertThat(captured.getAmount()).isEqualTo(new BigDecimal("450.50"));
        assertThat(captured.getCategory()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(captured.getDescription()).isEqualTo("Office team dinner");
        assertThat(captured.getExpenseDate()).isEqualTo(LocalDate.of(2026, 11, 28));

        assertThat(response.id()).isEqualTo(generatedId);
        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.title()).isEqualTo("Dinner at restaurant");
        assertThat(response.amount()).isEqualByComparingTo("450.50");
        assertThat(response.category()).isEqualTo(ExpenseCategory.FOOD);

        ArgumentCaptor<AlertEvaluationRequest> alertCaptor = ArgumentCaptor.forClass(AlertEvaluationRequest.class);
        verify(alertServiceClient).evaluateBudget(alertCaptor.capture());
        AlertEvaluationRequest evaluation = alertCaptor.getValue();
        assertThat(evaluation.userId()).isEqualTo(userId);
        assertThat(evaluation.category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(evaluation.month()).isEqualTo("2026-11");
        assertThat(evaluation.committedTotal()).isEqualTo(new BigDecimal("450.50"));
    }

    @Test
    void getExpenseById_existingOwnedExpense_returnsMappedResponse() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense expense = new Expense(userId, "Groceries", new BigDecimal("120.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 25));
        expense.setId(expenseId);
        expense.setCreatedAt(LocalDateTime.of(2026, 11, 25, 10, 0));
        expense.setUpdatedAt(LocalDateTime.of(2026, 11, 25, 10, 0));

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(expense));

        ExpenseResponse response = expenseService.getExpenseById(userId, expenseId);

        assertThat(response.id()).isEqualTo(expenseId);
        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.title()).isEqualTo("Groceries");
        assertThat(response.amount()).isEqualByComparingTo("120.00");
        assertThat(response.category()).isEqualTo(ExpenseCategory.FOOD);
    }

    @Test
    void getExpenseById_nonExistentOrNotOwned_throwsResourceNotFoundException() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> expenseService.getExpenseById(userId, expenseId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Expense not found");
    }

    @Test
    void updateExpense_validRequest_updatesFieldsAndPreservesIdAndOwnership() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Old title", new BigDecimal("100.00"), ExpenseCategory.FOOD, "Old desc", LocalDate.of(2026, 11, 10));
        existing.setId(expenseId);
        existing.setCreatedAt(LocalDateTime.of(2026, 11, 10, 8, 0));

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(any(), any(), any(), any()))
                .thenReturn(new BigDecimal("250.00"));

        ExpenseRequest updateRequest = new ExpenseRequest(
                "Electricity Bill",
                new BigDecimal("250.00"),
                ExpenseCategory.BILLS,
                "Power utility payment",
                LocalDate.of(2026, 11, 15)
        );

        ExpenseResponse response = expenseService.updateExpense(userId, expenseId, updateRequest);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).saveAndFlush(captor.capture());
        Expense updated = captor.getValue();

        assertThat(updated.getId()).isEqualTo(expenseId);
        assertThat(updated.getUserId()).isEqualTo(userId);
        assertThat(updated.getTitle()).isEqualTo("Electricity Bill");
        assertThat(updated.getAmount()).isEqualTo(new BigDecimal("250.00"));
        assertThat(updated.getCategory()).isEqualTo(ExpenseCategory.BILLS);
        assertThat(updated.getDescription()).isEqualTo("Power utility payment");
        assertThat(updated.getExpenseDate()).isEqualTo(LocalDate.of(2026, 11, 15));

        assertThat(response.id()).isEqualTo(expenseId);
        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.title()).isEqualTo("Electricity Bill");
        assertThat(response.amount()).isEqualByComparingTo("250.00");
    }

    @Test
    void updateExpense_nonExistentOrNotOwned_throwsResourceNotFoundException() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.empty());

        ExpenseRequest request = new ExpenseRequest("Title", new BigDecimal("50.00"), ExpenseCategory.OTHER, null, LocalDate.of(2026, 11, 1));

        assertThatThrownBy(() -> expenseService.updateExpense(userId, expenseId, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Expense not found");

        verify(alertServiceClient, never()).evaluateBudget(any());
    }

    @Test
    void deleteExpense_existingOwnedExpense_deletesAndFlushesAndNotifiesAlerts() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Subscription", new BigDecimal("199.00"), ExpenseCategory.ENTERTAINMENT, null, LocalDate.of(2026, 11, 5));
        existing.setId(expenseId);

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(any(), any(), any(), any())).thenReturn(BigDecimal.ZERO);

        expenseService.deleteExpense(userId, expenseId);

        verify(expenseRepository).delete(existing);
        verify(expenseRepository).flush();
        verify(alertServiceClient).evaluateBudget(any(AlertEvaluationRequest.class));
    }

    @Test
    void deleteExpense_nonExistentOrNotOwned_throwsResourceNotFoundException() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> expenseService.deleteExpense(userId, expenseId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Expense not found");

        verify(expenseRepository, never()).delete(any());
        verify(alertServiceClient, never()).evaluateBudget(any());
    }

    @Test
    void createExpense_failedPersistence_doesNotTriggerAlertEvaluation() {
        UUID userId = UUID.randomUUID();
        ExpenseRequest request = new ExpenseRequest("Dinner", new BigDecimal("100.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 28));

        when(expenseRepository.saveAndFlush(any(Expense.class)))
                .thenThrow(new DataIntegrityViolationException("Database error"));

        assertThatThrownBy(() -> expenseService.createExpense(userId, request))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(alertServiceClient, never()).evaluateBudget(any());
    }

    @Test
    void updateExpense_failedPersistence_doesNotTriggerAlertEvaluation() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Old", new BigDecimal("50.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 10));
        existing.setId(expenseId);

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        when(expenseRepository.saveAndFlush(any(Expense.class)))
                .thenThrow(new DataIntegrityViolationException("Database constraint failure"));

        ExpenseRequest request = new ExpenseRequest("New", new BigDecimal("60.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 10));

        assertThatThrownBy(() -> expenseService.updateExpense(userId, expenseId, request))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(alertServiceClient, never()).evaluateBudget(any());
    }

    @Test
    void deleteExpense_failedPersistence_doesNotTriggerAlertEvaluation() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Item", new BigDecimal("50.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 10));
        existing.setId(expenseId);

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        doThrow(new RuntimeException("DB delete failure")).when(expenseRepository).delete(existing);

        assertThatThrownBy(() -> expenseService.deleteExpense(userId, expenseId))
                .isInstanceOf(RuntimeException.class);

        verify(alertServiceClient, never()).evaluateBudget(any());
    }

    @Test
    void createExpense_alertServiceFailure_doesNotFailExpenseCreation() {
        UUID userId = UUID.randomUUID();
        ExpenseRequest request = new ExpenseRequest("Lunch", new BigDecimal("200.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 28));

        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> {
            Expense e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            e.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));
            e.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
            return e;
        });
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(any(), any(), any(), any())).thenReturn(new BigDecimal("200.00"));
        doThrow(new RuntimeException("Alert Service Down")).when(alertServiceClient).evaluateBudget(any());

        ExpenseResponse response = expenseService.createExpense(userId, request);

        assertThat(response).isNotNull();
        assertThat(response.title()).isEqualTo("Lunch");
        assertThat(response.amount()).isEqualByComparingTo("200.00");
    }

    @Test
    void updateExpense_alertServiceFailure_doesNotFailExpenseUpdate() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Old", new BigDecimal("100.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 10));
        existing.setId(expenseId);

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(any(), any(), any(), any())).thenReturn(new BigDecimal("150.00"));
        doThrow(new RuntimeException("Alert Service Connection Refused")).when(alertServiceClient).evaluateBudget(any());

        ExpenseRequest request = new ExpenseRequest("Updated", new BigDecimal("150.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 10));

        ExpenseResponse response = expenseService.updateExpense(userId, expenseId, request);

        assertThat(response).isNotNull();
        assertThat(response.title()).isEqualTo("Updated");
        assertThat(response.amount()).isEqualByComparingTo("150.00");
    }

    @Test
    void deleteExpense_alertServiceFailure_doesNotFailExpenseDeletion() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Item", new BigDecimal("50.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 10));
        existing.setId(expenseId);

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(any(), any(), any(), any())).thenReturn(BigDecimal.ZERO);
        doThrow(new RuntimeException("Alert Service Read Timeout")).when(alertServiceClient).evaluateBudget(any());

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> expenseService.deleteExpense(userId, expenseId));

        verify(expenseRepository).delete(existing);
        verify(expenseRepository).flush();
    }

    @Test
    void createExpense_transactionBoundary_persistsBeforeAlertNotification() {
        UUID userId = UUID.randomUUID();
        ExpenseRequest request = new ExpenseRequest("Lunch", new BigDecimal("150.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 28));

        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> {
            Expense e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            return e;
        });
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(any(), any(), any(), any())).thenReturn(new BigDecimal("150.00"));

        expenseService.createExpense(userId, request);

        InOrder inOrder = inOrder(expenseRepository, alertServiceClient);
        inOrder.verify(expenseRepository).saveAndFlush(any(Expense.class));
        inOrder.verify(alertServiceClient).evaluateBudget(any(AlertEvaluationRequest.class));
    }

    @Test
    void updateExpense_amountOnly_evaluatesSingleScope() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Groceries", new BigDecimal("100.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 10));
        existing.setId(expenseId);

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(any(), any(), any(), any())).thenReturn(new BigDecimal("150.00"));

        ExpenseRequest request = new ExpenseRequest("Groceries", new BigDecimal("150.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 10));

        expenseService.updateExpense(userId, expenseId, request);

        verify(alertServiceClient, times(1)).evaluateBudget(any(AlertEvaluationRequest.class));
    }

    @Test
    void updateExpense_categoryAndMonthChanged_evaluatesDualScopesWithoutDuplicates() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Item", new BigDecimal("200.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 25));
        existing.setId(expenseId);

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(eq(userId), eq(ExpenseCategory.FOOD), eq(LocalDate.of(2026, 11, 1)), eq(LocalDate.of(2026, 12, 1))))
                .thenReturn(new BigDecimal("800.00"));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(eq(userId), eq(ExpenseCategory.TRANSPORT), eq(LocalDate.of(2026, 12, 1)), eq(LocalDate.of(2027, 1, 1))))
                .thenReturn(new BigDecimal("200.00"));

        ExpenseRequest request = new ExpenseRequest("Item", new BigDecimal("200.00"), ExpenseCategory.TRANSPORT, null, LocalDate.of(2026, 12, 2));

        expenseService.updateExpense(userId, expenseId, request);

        ArgumentCaptor<AlertEvaluationRequest> captor = ArgumentCaptor.forClass(AlertEvaluationRequest.class);
        verify(alertServiceClient, times(2)).evaluateBudget(captor.capture());

        List<AlertEvaluationRequest> evaluations = captor.getAllValues();
        assertThat(evaluations).hasSize(2);
        assertThat(evaluations.get(0).category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(evaluations.get(0).month()).isEqualTo("2026-11");
        assertThat(evaluations.get(0).committedTotal()).isEqualByComparingTo("800.00");

        assertThat(evaluations.get(1).category()).isEqualTo(ExpenseCategory.TRANSPORT);
        assertThat(evaluations.get(1).month()).isEqualTo("2026-12");
        assertThat(evaluations.get(1).committedTotal()).isEqualByComparingTo("200.00");
    }

    // ==========================================
    // 2. Filtering & Pagination
    // ==========================================

    @Test
    void getExpenses_validPagination_returnsPagedResponse() {
        UUID userId = UUID.randomUUID();
        Expense e1 = new Expense(userId, "Item 1", new BigDecimal("10.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 2));
        e1.setId(UUID.randomUUID());
        Expense e2 = new Expense(userId, "Item 2", new BigDecimal("20.00"), ExpenseCategory.TRANSPORT, null, LocalDate.of(2026, 11, 3));
        e2.setId(UUID.randomUUID());

        Page<Expense> page = new PageImpl<>(List.of(e1, e2), PageRequest.of(0, 20), 2);
        when(expenseRepository.findByUserIdOrderByExpenseDateDescCreatedAtDesc(userId, PageRequest.of(0, 20))).thenReturn(page);

        PagedExpenseResponse response = expenseService.getExpenses(userId, 0, 20);

        assertThat(response.content()).hasSize(2);
        assertThat(response.totalElements()).isEqualTo(2);
        assertThat(response.totalPages()).isEqualTo(1);
        assertThat(response.currentPage()).isEqualTo(0);
    }

    @Test
    void getExpenses_emptyPage_returnsEmptyPagedResponse() {
        UUID userId = UUID.randomUUID();
        when(expenseRepository.findByUserIdOrderByExpenseDateDescCreatedAtDesc(userId, PageRequest.of(0, 20))).thenReturn(Page.empty());

        PagedExpenseResponse response = expenseService.getExpenses(userId, 0, 20);

        assertThat(response.content()).isEmpty();
        assertThat(response.totalElements()).isEqualTo(0);
        assertThat(response.totalPages()).isEqualTo(1);
        assertThat(response.currentPage()).isEqualTo(0);
    }

    @ParameterizedTest
    @CsvSource({
            "-1, 20",
            "0, 0",
            "0, -1",
            "0, 101",
            "-5, -5",
            "2, 105"
    })
    void getExpenses_invalidPaginationParameters_throwsInvalidRequestException(int page, int size) {
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> expenseService.getExpenses(userId, page, size))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("Invalid pagination parameters: page >= 0 and 1 <= size <= 100");

        verify(expenseRepository, never()).findByUserIdOrderByExpenseDateDescCreatedAtDesc(any(), any());
    }

    @ParameterizedTest
    @CsvSource({
            "0, 1",
            "0, 100",
            "5, 50"
    })
    void getExpenses_boundaryPaginationParameters_queriesRepository(int page, int size) {
        UUID userId = UUID.randomUUID();
        when(expenseRepository.findByUserIdOrderByExpenseDateDescCreatedAtDesc(userId, PageRequest.of(page, size)))
                .thenReturn(Page.empty());

        PagedExpenseResponse response = expenseService.getExpenses(userId, page, size);

        assertThat(response).isNotNull();
        verify(expenseRepository).findByUserIdOrderByExpenseDateDescCreatedAtDesc(userId, PageRequest.of(page, size));
    }

    @Test
    void getExpensesByCategory_matchingCategory_returnsCategoryExpenses() {
        UUID userId = UUID.randomUUID();
        Expense e1 = new Expense(userId, "Bus fare", new BigDecimal("25.00"), ExpenseCategory.TRANSPORT, null, LocalDate.of(2026, 11, 1));
        e1.setId(UUID.randomUUID());
        Expense e2 = new Expense(userId, "Train ticket", new BigDecimal("150.00"), ExpenseCategory.TRANSPORT, null, LocalDate.of(2026, 11, 10));
        e2.setId(UUID.randomUUID());

        when(expenseRepository.findByUserIdAndCategoryOrderByExpenseDateDescCreatedAtDesc(userId, ExpenseCategory.TRANSPORT))
                .thenReturn(List.of(e1, e2));

        List<ExpenseResponse> results = expenseService.getExpensesByCategory(userId, ExpenseCategory.TRANSPORT);

        assertThat(results).hasSize(2);
        assertThat(results.get(0).category()).isEqualTo(ExpenseCategory.TRANSPORT);
        assertThat(results.get(1).category()).isEqualTo(ExpenseCategory.TRANSPORT);
    }

    @Test
    void getExpensesByCategory_noMatchingExpenses_returnsEmptyList() {
        UUID userId = UUID.randomUUID();
        when(expenseRepository.findByUserIdAndCategoryOrderByExpenseDateDescCreatedAtDesc(userId, ExpenseCategory.HEALTH))
                .thenReturn(List.of());

        List<ExpenseResponse> results = expenseService.getExpensesByCategory(userId, ExpenseCategory.HEALTH);

        assertThat(results).isEmpty();
    }

    @Test
    void getInternalUserExpenses_withValidMonth_delegatesToMonthlyQuery() {
        UUID userId = UUID.randomUUID();
        Expense e1 = new Expense(userId, "Rent", new BigDecimal("12000.00"), ExpenseCategory.BILLS, null, LocalDate.of(2026, 11, 1));
        e1.setId(UUID.randomUUID());

        when(expenseRepository.findByUserIdAndExpenseDateGreaterThanEqualAndExpenseDateLessThanOrderByExpenseDateDescCreatedAtDesc(
                userId, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)))
                .thenReturn(List.of(e1));

        List<ExpenseResponse> results = expenseService.getInternalUserExpenses(userId, "2026-11");

        assertThat(results).hasSize(1);
        assertThat(results.getFirst().title()).isEqualTo("Rent");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void getInternalUserExpenses_withNullOrBlankMonth_queriesAllExpensesForUser(String month) {
        UUID userId = UUID.randomUUID();
        Expense e1 = new Expense(userId, "Expense 1", new BigDecimal("50.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 1));
        e1.setId(UUID.randomUUID());

        when(expenseRepository.findByUserIdOrderByExpenseDateDescCreatedAtDesc(userId))
                .thenReturn(List.of(e1));

        List<ExpenseResponse> results = expenseService.getInternalUserExpenses(userId, month);

        assertThat(results).hasSize(1);
        verify(expenseRepository).findByUserIdOrderByExpenseDateDescCreatedAtDesc(userId);
    }

    // ==========================================
    // 3. Financial Accuracy & Aggregation
    // ==========================================

    @Test
    void getCategoryTotal_validMonthAndCategory_returnsExactBigDecimalTotal() {
        UUID userId = UUID.randomUUID();
        BigDecimal expectedTotal = new BigDecimal("8765.43");

        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(
                userId, ExpenseCategory.FOOD, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)))
                .thenReturn(expectedTotal);

        CategoryTotalResponse response = expenseService.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11");

        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(response.month()).isEqualTo("2026-11");
        assertThat(response.totalSpent()).isEqualByComparingTo(expectedTotal);
        assertThat(response.totalSpent().scale()).isEqualTo(2);
        assertThat(response.evaluatedAt()).isNotNull();
    }

    @Test
    void getCategoryTotal_nullSumFromRepository_returnsBigDecimalZero() {
        UUID userId = UUID.randomUUID();
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(any(), any(), any(), any()))
                .thenReturn(null);

        CategoryTotalResponse response = expenseService.getCategoryTotal(userId, ExpenseCategory.TRAVEL, "2026-11");

        assertThat(response.totalSpent()).isEqualTo(BigDecimal.ZERO);
    }

    // ==========================================
    // 4. Calendar Boundaries & Month Handling
    // ==========================================

    @Test
    void getExpensesByMonth_normalMonth_calculatesInclusiveStartAndExclusiveEnd() {
        UUID userId = UUID.randomUUID();
        when(expenseRepository.findByUserIdAndExpenseDateGreaterThanEqualAndExpenseDateLessThanOrderByExpenseDateDescCreatedAtDesc(
                userId, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)))
                .thenReturn(List.of());

        List<ExpenseResponse> results = expenseService.getExpensesByMonth(userId, "2026-11");

        assertThat(results).isEmpty();
        verify(expenseRepository).findByUserIdAndExpenseDateGreaterThanEqualAndExpenseDateLessThanOrderByExpenseDateDescCreatedAtDesc(
                userId, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1));
    }

    @Test
    void getExpensesByMonth_leapYearFebruary_calculatesLeapYearBoundary() {
        UUID userId = UUID.randomUUID();
        when(expenseRepository.findByUserIdAndExpenseDateGreaterThanEqualAndExpenseDateLessThanOrderByExpenseDateDescCreatedAtDesc(
                userId, LocalDate.of(2024, 2, 1), LocalDate.of(2024, 3, 1)))
                .thenReturn(List.of());

        List<ExpenseResponse> results = expenseService.getExpensesByMonth(userId, "2024-02");

        assertThat(results).isEmpty();
        verify(expenseRepository).findByUserIdAndExpenseDateGreaterThanEqualAndExpenseDateLessThanOrderByExpenseDateDescCreatedAtDesc(
                userId, LocalDate.of(2024, 2, 1), LocalDate.of(2024, 3, 1));
    }

    @Test
    void getExpensesByMonth_nonLeapYearFebruary_calculatesNonLeapYearBoundary() {
        UUID userId = UUID.randomUUID();
        when(expenseRepository.findByUserIdAndExpenseDateGreaterThanEqualAndExpenseDateLessThanOrderByExpenseDateDescCreatedAtDesc(
                userId, LocalDate.of(2025, 2, 1), LocalDate.of(2025, 3, 1)))
                .thenReturn(List.of());

        List<ExpenseResponse> results = expenseService.getExpensesByMonth(userId, "2025-02");

        assertThat(results).isEmpty();
        verify(expenseRepository).findByUserIdAndExpenseDateGreaterThanEqualAndExpenseDateLessThanOrderByExpenseDateDescCreatedAtDesc(
                userId, LocalDate.of(2025, 2, 1), LocalDate.of(2025, 3, 1));
    }

    @Test
    void getExpensesByMonth_decemberToJanuaryTransition_calculatesYearBoundary() {
        UUID userId = UUID.randomUUID();
        when(expenseRepository.findByUserIdAndExpenseDateGreaterThanEqualAndExpenseDateLessThanOrderByExpenseDateDescCreatedAtDesc(
                userId, LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1)))
                .thenReturn(List.of());

        List<ExpenseResponse> results = expenseService.getExpensesByMonth(userId, "2026-12");

        assertThat(results).isEmpty();
        verify(expenseRepository).findByUserIdAndExpenseDateGreaterThanEqualAndExpenseDateLessThanOrderByExpenseDateDescCreatedAtDesc(
                userId, LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1));
    }

    @Test
    void getCategoryTotal_leapYearFebruary_usesCorrectDateRange() {
        UUID userId = UUID.randomUUID();
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(
                userId, ExpenseCategory.FOOD, LocalDate.of(2024, 2, 1), LocalDate.of(2024, 3, 1)))
                .thenReturn(new BigDecimal("100.00"));

        CategoryTotalResponse response = expenseService.getCategoryTotal(userId, ExpenseCategory.FOOD, "2024-02");

        assertThat(response.totalSpent()).isEqualByComparingTo("100.00");
        verify(expenseRepository).sumAmountByUserIdAndCategoryAndDateRange(
                userId, ExpenseCategory.FOOD, LocalDate.of(2024, 2, 1), LocalDate.of(2024, 3, 1));
    }

    @Test
    void getCategoryTotal_decemberTransition_usesCorrectDateRange() {
        UUID userId = UUID.randomUUID();
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(
                userId, ExpenseCategory.SHOPPING, LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1)))
                .thenReturn(new BigDecimal("3500.00"));

        CategoryTotalResponse response = expenseService.getCategoryTotal(userId, ExpenseCategory.SHOPPING, "2026-12");

        assertThat(response.totalSpent()).isEqualByComparingTo("3500.00");
        verify(expenseRepository).sumAmountByUserIdAndCategoryAndDateRange(
                userId, ExpenseCategory.SHOPPING, LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "2026-1",
            "2026-111",
            "2026/11",
            "invalid",
            "2026-11-01",
            "26-11",
            ""
    })
    void getExpensesByMonth_invalidMonthFormat_throwsInvalidRequestException(String month) {
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> expenseService.getExpensesByMonth(userId, month))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("Month must be in YYYY-MM format");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "2026-00",
            "2026-13",
            "2026-99"
    })
    void getExpensesByMonth_invalidMonthValue_throwsInvalidRequestException(String month) {
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> expenseService.getExpensesByMonth(userId, month))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageStartingWith("Invalid month value:");
    }

    @Test
    void getExpensesByMonth_nullMonth_throwsInvalidRequestException() {
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> expenseService.getExpensesByMonth(userId, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("Month must be in YYYY-MM format");
    }

    @Test
    void getCategoryTotal_invalidMonth_throwsInvalidRequestException() {
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> expenseService.getCategoryTotal(userId, ExpenseCategory.FOOD, "invalid"))
                .isInstanceOf(InvalidRequestException.class);
    }
}
