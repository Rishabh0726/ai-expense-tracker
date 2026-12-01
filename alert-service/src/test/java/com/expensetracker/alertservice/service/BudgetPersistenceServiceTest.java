package com.expensetracker.alertservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expensetracker.alertservice.dto.CreateBudgetRequest;
import com.expensetracker.alertservice.entity.Budget;
import com.expensetracker.alertservice.entity.ExpenseCategory;
import com.expensetracker.alertservice.exception.AccessDeniedException;
import com.expensetracker.alertservice.exception.ResourceNotFoundException;
import com.expensetracker.alertservice.repository.BudgetRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BudgetPersistenceServiceTest {

    @Mock
    private BudgetRepository budgetRepository;

    @Mock
    private AlertEvaluationService alertEvaluationService;

    private Clock clock;
    private BudgetPersistenceService persistenceService;
    private UUID userId;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-11-20T10:00:00Z"), ZoneId.of("UTC"));
        persistenceService = new BudgetPersistenceService(budgetRepository, alertEvaluationService, clock);
        userId = UUID.randomUUID();
    }

    @Test
    void saveNewBudgetWithInitialAlerts_valid_persistsAndEvaluatesAlertsAtomically() {
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11"
        );
        LocalDateTime evalTime = LocalDateTime.of(2026, 11, 20, 10, 0);

        when(budgetRepository.save(any(Budget.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(alertEvaluationService.evaluateBudgetById(any(), eq(new BigDecimal("2500.00")), any(), eq(true)))
                .thenReturn(Collections.emptyList());

        Budget saved = persistenceService.saveNewBudgetWithInitialAlerts(
                userId, request, new BigDecimal("2500.00"), evalTime);

        assertThat(saved).isNotNull();
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getCategory()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(saved.getMonthlyLimit()).isEqualByComparingTo("5000.00");
        assertThat(saved.getLastEvaluatedTotal()).isEqualByComparingTo("2500.00");
        verify(budgetRepository).save(any(Budget.class));
        verify(alertEvaluationService).evaluateBudgetById(eq(saved.getId()), eq(new BigDecimal("2500.00")), any(), eq(true));
    }

    @Test
    void executeUpdateWithReevaluation_validOwner_locksAndReevaluates() {
        UUID budgetId = UUID.randomUUID();
        Budget budget = new Budget(budgetId, userId, ExpenseCategory.FOOD, new BigDecimal("5000.00"), "2026-11", LocalDateTime.now());

        when(budgetRepository.findByIdForUpdate(budgetId.toString()))
                .thenReturn(Optional.of(budget));
        when(budgetRepository.save(any(Budget.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(alertEvaluationService.evaluateBudgetById(eq(budgetId), eq(new BigDecimal("4500.00")), any(), eq(true)))
                .thenReturn(Collections.emptyList());

        Budget updated = persistenceService.executeUpdateWithReevaluation(
                userId, budgetId, new BigDecimal("4000.00"), new BigDecimal("4500.00"), LocalDateTime.now());

        assertThat(updated.getMonthlyLimit()).isEqualByComparingTo("4000.00");
        verify(budgetRepository).findByIdForUpdate(budgetId.toString());
        verify(alertEvaluationService).evaluateBudgetById(eq(budgetId), eq(new BigDecimal("4500.00")), any(), eq(true));
        verify(budgetRepository).save(budget);
    }

    @Test
    void executeUpdateWithReevaluation_crossUserAccess_throwsAccessDeniedExceptionUnderLock() {
        UUID budgetId = UUID.randomUUID();
        UUID otherUser = UUID.randomUUID();
        Budget budget = new Budget(budgetId, otherUser, ExpenseCategory.FOOD, new BigDecimal("5000.00"), "2026-11", LocalDateTime.now());

        when(budgetRepository.findByIdForUpdate(budgetId.toString()))
                .thenReturn(Optional.of(budget));

        assertThatThrownBy(() -> persistenceService.executeUpdateWithReevaluation(
                userId, budgetId, new BigDecimal("4000.00"), new BigDecimal("4500.00"), LocalDateTime.now()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("does not own budget");

        verify(budgetRepository, never()).save(any());
        verify(alertEvaluationService, never()).evaluateBudgetById(any(), any(), any(), any(Boolean.class));
    }

    @Test
    void deleteBudget_validOwner_locksAndDeletes() {
        UUID budgetId = UUID.randomUUID();
        Budget budget = new Budget(budgetId, userId, ExpenseCategory.FOOD, new BigDecimal("5000.00"), "2026-11", LocalDateTime.now());

        when(budgetRepository.findByIdForUpdate(budgetId.toString()))
                .thenReturn(Optional.of(budget));

        persistenceService.deleteBudget(userId, budgetId);

        verify(budgetRepository).findByIdForUpdate(budgetId.toString());
        verify(budgetRepository).delete(budget);
    }

    @Test
    void deleteBudget_crossUser_throwsAccessDeniedException() {
        UUID budgetId = UUID.randomUUID();
        UUID otherUser = UUID.randomUUID();
        Budget budget = new Budget(budgetId, otherUser, ExpenseCategory.FOOD, new BigDecimal("5000.00"), "2026-11", LocalDateTime.now());

        when(budgetRepository.findByIdForUpdate(budgetId.toString()))
                .thenReturn(Optional.of(budget));

        assertThatThrownBy(() -> persistenceService.deleteBudget(userId, budgetId))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("does not own budget");

        verify(budgetRepository, never()).delete(any());
    }

    @Test
    void deleteBudget_notFound_throwsResourceNotFoundException() {
        UUID budgetId = UUID.randomUUID();
        when(budgetRepository.findByIdForUpdate(budgetId.toString()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> persistenceService.deleteBudget(userId, budgetId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("not found");
    }
}
