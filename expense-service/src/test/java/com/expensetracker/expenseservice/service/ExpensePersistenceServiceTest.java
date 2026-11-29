package com.expensetracker.expenseservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expensetracker.expenseservice.dto.AlertEvaluationRequest;
import com.expensetracker.expenseservice.dto.ExpenseRequest;
import com.expensetracker.expenseservice.entity.Expense;
import com.expensetracker.expenseservice.entity.ExpenseCategory;
import com.expensetracker.expenseservice.exception.ResourceNotFoundException;
import com.expensetracker.expenseservice.mapper.ExpenseMapper;
import com.expensetracker.expenseservice.repository.ExpenseRepository;
import com.expensetracker.expenseservice.service.ExpensePersistenceService.PersistedExpenseResult;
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
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ExpensePersistenceServiceTest {

    @Mock
    private ExpenseRepository expenseRepository;

    private ExpenseMapper expenseMapper;
    private ExpensePersistenceService persistenceService;

    @BeforeEach
    void setUp() {
        expenseMapper = new ExpenseMapper();
        persistenceService = new ExpensePersistenceService(expenseRepository, expenseMapper);
    }

    @Test
    void createAndComputeScopes_validRequest_assignsAuthenticatedOwnerAndTrimsTitle() {
        UUID userId = UUID.randomUUID();
        ExpenseRequest request = new ExpenseRequest(
                "  Office Lunch  ",
                new BigDecimal("750.00"),
                ExpenseCategory.FOOD,
                "Team dining",
                LocalDate.of(2026, 11, 20)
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
                .thenReturn(new BigDecimal("750.00"));

        PersistedExpenseResult result = persistenceService.createAndComputeScopes(userId, request);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).saveAndFlush(captor.capture());
        Expense captured = captor.getValue();

        assertThat(captured.getUserId()).isEqualTo(userId);
        assertThat(captured.getTitle()).isEqualTo("Office Lunch");
        assertThat(captured.getAmount()).isEqualTo(new BigDecimal("750.00"));
        assertThat(captured.getCategory()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(captured.getDescription()).isEqualTo("Team dining");
        assertThat(captured.getExpenseDate()).isEqualTo(LocalDate.of(2026, 11, 20));

        assertThat(result.response().id()).isEqualTo(generatedId);
        assertThat(result.response().userId()).isEqualTo(userId);
        assertThat(result.response().title()).isEqualTo("Office Lunch");
        assertThat(result.response().amount()).isEqualTo(new BigDecimal("750.00"));

        assertThat(result.affectedScopes()).hasSize(1);
        AlertEvaluationRequest scope = result.affectedScopes().getFirst();
        assertThat(scope.userId()).isEqualTo(userId);
        assertThat(scope.category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(scope.month()).isEqualTo("2026-11");
        assertThat(scope.committedTotal()).isEqualTo(new BigDecimal("750.00"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n  "})
    void createAndComputeScopes_blankOrWhitespaceDescription_normalizesToNull(String description) {
        UUID userId = UUID.randomUUID();
        ExpenseRequest request = new ExpenseRequest(
                "Metro pass",
                new BigDecimal("50.00"),
                ExpenseCategory.TRANSPORT,
                description,
                LocalDate.of(2026, 11, 1)
        );

        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(any(), any(), any(), any()))
                .thenReturn(new BigDecimal("50.00"));

        persistenceService.createAndComputeScopes(userId, request);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getDescription()).isNull();
    }

    @Test
    void createAndComputeScopes_untrimmedDescription_trimsWhitespace() {
        UUID userId = UUID.randomUUID();
        ExpenseRequest request = new ExpenseRequest(
                "Books",
                new BigDecimal("120.00"),
                ExpenseCategory.EDUCATION,
                "   Reference textbook   ",
                LocalDate.of(2026, 11, 5)
        );

        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(any(), any(), any(), any()))
                .thenReturn(new BigDecimal("120.00"));

        persistenceService.createAndComputeScopes(userId, request);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getDescription()).isEqualTo("Reference textbook");
    }

    @Test
    void updateAndComputeScopes_sameCategoryAndMonth_computesSingleScope() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Old title", new BigDecimal("100.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 10));
        existing.setId(expenseId);

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(eq(userId), eq(ExpenseCategory.FOOD), eq(LocalDate.of(2026, 11, 1)), eq(LocalDate.of(2026, 12, 1))))
                .thenReturn(new BigDecimal("180.00"));

        ExpenseRequest request = new ExpenseRequest("Updated title", new BigDecimal("180.00"), ExpenseCategory.FOOD, "Updated desc", LocalDate.of(2026, 11, 15));

        PersistedExpenseResult result = persistenceService.updateAndComputeScopes(userId, expenseId, request);

        assertThat(result.affectedScopes()).hasSize(1);
        AlertEvaluationRequest eval = result.affectedScopes().getFirst();
        assertThat(eval.category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(eval.month()).isEqualTo("2026-11");
        assertThat(eval.committedTotal()).isEqualTo(new BigDecimal("180.00"));
    }

    @Test
    void updateAndComputeScopes_differentCategory_computesDualScopes() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Dinner", new BigDecimal("500.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 10));
        existing.setId(expenseId);

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(eq(userId), eq(ExpenseCategory.FOOD), eq(LocalDate.of(2026, 11, 1)), eq(LocalDate.of(2026, 12, 1))))
                .thenReturn(new BigDecimal("1200.00"));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(eq(userId), eq(ExpenseCategory.TRANSPORT), eq(LocalDate.of(2026, 11, 1)), eq(LocalDate.of(2026, 12, 1))))
                .thenReturn(new BigDecimal("500.00"));

        ExpenseRequest request = new ExpenseRequest("Cab fare", new BigDecimal("500.00"), ExpenseCategory.TRANSPORT, "Uber", LocalDate.of(2026, 11, 10));

        PersistedExpenseResult result = persistenceService.updateAndComputeScopes(userId, expenseId, request);

        assertThat(result.affectedScopes()).hasSize(2);
        assertThat(result.affectedScopes().get(0).category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(result.affectedScopes().get(0).committedTotal()).isEqualTo(new BigDecimal("1200.00"));
        assertThat(result.affectedScopes().get(1).category()).isEqualTo(ExpenseCategory.TRANSPORT);
        assertThat(result.affectedScopes().get(1).committedTotal()).isEqualTo(new BigDecimal("500.00"));
    }

    @Test
    void updateAndComputeScopes_differentMonth_computesDualScopes() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Groceries", new BigDecimal("300.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 28));
        existing.setId(expenseId);

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(eq(userId), eq(ExpenseCategory.FOOD), eq(LocalDate.of(2026, 11, 1)), eq(LocalDate.of(2026, 12, 1))))
                .thenReturn(new BigDecimal("1000.00"));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(eq(userId), eq(ExpenseCategory.FOOD), eq(LocalDate.of(2026, 12, 1)), eq(LocalDate.of(2027, 1, 1))))
                .thenReturn(new BigDecimal("300.00"));

        ExpenseRequest request = new ExpenseRequest("Groceries", new BigDecimal("300.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 12, 2));

        PersistedExpenseResult result = persistenceService.updateAndComputeScopes(userId, expenseId, request);

        assertThat(result.affectedScopes()).hasSize(2);
        assertThat(result.affectedScopes().get(0).month()).isEqualTo("2026-11");
        assertThat(result.affectedScopes().get(1).month()).isEqualTo("2026-12");
    }

    @Test
    void updateAndComputeScopes_validRequest_preservesIdAndOwnership() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Old title", new BigDecimal("100.00"), ExpenseCategory.FOOD, "Old desc", LocalDate.of(2026, 11, 10));
        existing.setId(expenseId);

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(any(), any(), any(), any())).thenReturn(BigDecimal.ZERO);

        ExpenseRequest request = new ExpenseRequest("New title", new BigDecimal("200.00"), ExpenseCategory.ENTERTAINMENT, "Movie", LocalDate.of(2026, 11, 12));

        persistenceService.updateAndComputeScopes(userId, expenseId, request);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).saveAndFlush(captor.capture());
        Expense updated = captor.getValue();

        assertThat(updated.getId()).isEqualTo(expenseId);
        assertThat(updated.getUserId()).isEqualTo(userId);
        assertThat(updated.getTitle()).isEqualTo("New title");
        assertThat(updated.getAmount()).isEqualTo(new BigDecimal("200.00"));
        assertThat(updated.getCategory()).isEqualTo(ExpenseCategory.ENTERTAINMENT);
        assertThat(updated.getDescription()).isEqualTo("Movie");
    }

    @Test
    void updateAndComputeScopes_notOwnedOrNonExistent_throwsResourceNotFoundException() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.empty());

        ExpenseRequest request = new ExpenseRequest("Title", new BigDecimal("10.00"), ExpenseCategory.OTHER, null, LocalDate.of(2026, 11, 1));

        assertThatThrownBy(() -> persistenceService.updateAndComputeScopes(userId, expenseId, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Expense not found");

        verify(expenseRepository, never()).saveAndFlush(any());
    }

    @Test
    void deleteAndComputeScopes_existingExpense_deletesAndFlushesAndComputesScope() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        Expense existing = new Expense(userId, "Lunch", new BigDecimal("400.00"), ExpenseCategory.FOOD, null, LocalDate.of(2026, 11, 15));
        existing.setId(expenseId);

        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.of(existing));
        when(expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(eq(userId), eq(ExpenseCategory.FOOD), eq(LocalDate.of(2026, 11, 1)), eq(LocalDate.of(2026, 12, 1))))
                .thenReturn(BigDecimal.ZERO);

        List<AlertEvaluationRequest> scopes = persistenceService.deleteAndComputeScopes(userId, expenseId);

        verify(expenseRepository).delete(existing);
        verify(expenseRepository).flush();
        assertThat(scopes).hasSize(1);
        assertThat(scopes.getFirst().category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(scopes.getFirst().month()).isEqualTo("2026-11");
        assertThat(scopes.getFirst().committedTotal()).isEqualTo(BigDecimal.ZERO);
    }

    @Test
    void deleteAndComputeScopes_notOwnedOrNonExistent_throwsResourceNotFoundException() {
        UUID userId = UUID.randomUUID();
        UUID expenseId = UUID.randomUUID();
        when(expenseRepository.findByIdAndUserId(expenseId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> persistenceService.deleteAndComputeScopes(userId, expenseId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Expense not found");

        verify(expenseRepository, never()).delete(any());
        verify(expenseRepository, never()).flush();
    }
}
