package com.expensetracker.alertservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expensetracker.alertservice.entity.Alert;
import com.expensetracker.alertservice.entity.AlertType;
import com.expensetracker.alertservice.entity.Budget;
import com.expensetracker.alertservice.entity.ExpenseCategory;
import com.expensetracker.alertservice.repository.AlertRepository;
import com.expensetracker.alertservice.repository.BudgetRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class AlertEvaluationServiceTest {

    @Mock
    private BudgetRepository budgetRepository;

    @Mock
    private AlertRepository alertRepository;

    private Clock clock;
    private AlertEvaluationService service;
    private UUID userId;
    private UUID budgetId;
    private Budget budget;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-11-20T10:00:00Z"), ZoneId.of("UTC"));
        service = new AlertEvaluationService(budgetRepository, alertRepository, clock);
        userId = UUID.randomUUID();
        budgetId = UUID.randomUUID();
        budget = new Budget(
                budgetId,
                userId,
                ExpenseCategory.FOOD,
                new BigDecimal("10000.00"),
                "2026-11",
                LocalDateTime.of(2026, 11, 1, 0, 0)
        );
    }

    @Test
    void evaluateCommittedTotal_noMatchingBudget_returnsEmptyNoOp() {
        when(budgetRepository.findByUserIdAndCategoryAndMonthForUpdate(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(Optional.empty());

        List<Alert> alerts = service.evaluateCommittedTotal(
                userId, ExpenseCategory.FOOD, "2026-11", new BigDecimal("5000.00"), LocalDateTime.now());

        assertThat(alerts).isEmpty();
        verify(alertRepository, never()).save(any());
    }

    @Test
    void evaluateCommittedTotal_firstEvaluation_generatesAlerts() {
        when(budgetRepository.findByUserIdAndCategoryAndMonthForUpdate(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(Optional.of(budget));
        when(alertRepository.findAlertTypesByBudgetId(budgetId.toString()))
                .thenReturn(Collections.emptySet());
        when(alertRepository.save(any(Alert.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        LocalDateTime evalTime = LocalDateTime.of(2026, 11, 15, 12, 0);
        List<Alert> alerts = service.evaluateCommittedTotal(
                userId, ExpenseCategory.FOOD, "2026-11", new BigDecimal("8500.00"), evalTime);

        assertThat(alerts).hasSize(2);
        assertThat(alerts).extracting(Alert::getAlertType)
                .containsExactly(AlertType.THRESHOLD_50, AlertType.THRESHOLD_80);
        assertThat(budget.getLastEvaluatedAt()).isEqualTo(evalTime);
        verify(budgetRepository).save(budget);
    }

    @Test
    void evaluateCommittedTotal_staleEvaluation_ignoresSnapshot() {
        budget.setLastEvaluatedAt(LocalDateTime.of(2026, 11, 20, 10, 0));
        when(budgetRepository.findByUserIdAndCategoryAndMonthForUpdate(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(Optional.of(budget));

        // Incoming is older than persisted lastEvaluatedAt
        LocalDateTime olderEvalTime = LocalDateTime.of(2026, 11, 19, 10, 0);
        List<Alert> alerts = service.evaluateCommittedTotal(
                userId, ExpenseCategory.FOOD, "2026-11", new BigDecimal("9000.00"), olderEvalTime);

        assertThat(alerts).isEmpty();
        verify(alertRepository, never()).save(any());
    }

    @Test
    void evaluateCommittedTotal_sameTimestampPolicy_isIgnored() {
        LocalDateTime sameTime = LocalDateTime.of(2026, 11, 20, 10, 0);
        budget.setLastEvaluatedAt(sameTime);
        when(budgetRepository.findByUserIdAndCategoryAndMonthForUpdate(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(Optional.of(budget));

        List<Alert> alerts = service.evaluateCommittedTotal(
                userId, ExpenseCategory.FOOD, "2026-11", new BigDecimal("8000.00"), sameTime);

        assertThat(alerts).isEmpty();
        verify(alertRepository, never()).save(any());
    }

    @Test
    void evaluateCommittedTotal_spendingDecreases_doesNotRemoveAlerts() {
        budget.setLastEvaluatedAt(LocalDateTime.of(2026, 11, 15, 10, 0));
        when(budgetRepository.findByUserIdAndCategoryAndMonthForUpdate(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(Optional.of(budget));
        when(alertRepository.findAlertTypesByBudgetId(budgetId.toString()))
                .thenReturn(Set.of(AlertType.THRESHOLD_50, AlertType.THRESHOLD_80));

        // Spending reduced from 8000 to 4000
        LocalDateTime newerTime = LocalDateTime.of(2026, 11, 16, 10, 0);
        List<Alert> alerts = service.evaluateCommittedTotal(
                userId, ExpenseCategory.FOOD, "2026-11", new BigDecimal("4000.00"), newerTime);

        assertThat(alerts).isEmpty();
        assertThat(budget.getLastEvaluatedAt()).isEqualTo(newerTime);
        verify(alertRepository, never()).delete(any());
    }

    @Test
    void evaluateCommittedTotal_spendingIncreasesAgain_doesNotRegenerateExistingAlerts() {
        budget.setLastEvaluatedAt(LocalDateTime.of(2026, 11, 16, 10, 0));
        when(budgetRepository.findByUserIdAndCategoryAndMonthForUpdate(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(Optional.of(budget));
        when(alertRepository.findAlertTypesByBudgetId(budgetId.toString()))
                .thenReturn(Set.of(AlertType.THRESHOLD_50, AlertType.THRESHOLD_80));

        // Spending increases back up to 8500
        LocalDateTime newerTime = LocalDateTime.of(2026, 11, 17, 10, 0);
        List<Alert> alerts = service.evaluateCommittedTotal(
                userId, ExpenseCategory.FOOD, "2026-11", new BigDecimal("8500.00"), newerTime);

        assertThat(alerts).isEmpty();
    }

    @Test
    void evaluateBudgetById_forceReevaluate_evaluatesEvenIfTimestampNotNewer() {
        LocalDateTime past = LocalDateTime.of(2026, 11, 10, 0, 0);
        budget.setLastEvaluatedAt(LocalDateTime.of(2026, 11, 15, 0, 0));
        budget.setLastEvaluatedTotal(new BigDecimal("6000.00"));

        when(budgetRepository.findByIdForUpdate(budgetId.toString()))
                .thenReturn(Optional.of(budget));
        when(alertRepository.findAlertTypesByBudgetId(budgetId.toString()))
                .thenReturn(Collections.emptySet());
        when(alertRepository.save(any(Alert.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        List<Alert> alerts = service.evaluateBudgetById(budgetId, new BigDecimal("5000.00"), past, true);

        assertThat(alerts).extracting(Alert::getAlertType)
                .containsExactly(AlertType.THRESHOLD_50);
    }

    @Test
    void evaluateCommittedTotal_persistenceFailure_propagatesException() {
        when(budgetRepository.findByUserIdAndCategoryAndMonthForUpdate(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(Optional.of(budget));
        when(alertRepository.findAlertTypesByBudgetId(budgetId.toString()))
                .thenReturn(Collections.emptySet());
        when(alertRepository.save(any(Alert.class)))
                .thenThrow(new DataIntegrityViolationException("Persistence constraint failure"));

        LocalDateTime evalTime = LocalDateTime.of(2026, 11, 15, 12, 0);

        assertThatThrownBy(() -> service.evaluateCommittedTotal(
                userId, ExpenseCategory.FOOD, "2026-11", new BigDecimal("5000.00"), evalTime))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void evaluateCommittedTotal_microsecondPrecision_normalizesCorrectly() {
        LocalDateTime nanoTime = LocalDateTime.of(2026, 11, 20, 10, 0, 0, 123456789);
        when(budgetRepository.findByUserIdAndCategoryAndMonthForUpdate(userId.toString(), ExpenseCategory.FOOD, "2026-11"))
                .thenReturn(Optional.of(budget));
        when(alertRepository.findAlertTypesByBudgetId(budgetId.toString()))
                .thenReturn(Collections.emptySet());
        when(alertRepository.save(any(Alert.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        List<Alert> alerts = service.evaluateCommittedTotal(
                userId, ExpenseCategory.FOOD, "2026-11", new BigDecimal("5000.00"), nanoTime);

        assertThat(alerts).hasSize(1);
        assertThat(budget.getLastEvaluatedAt().getNano()).isEqualTo(123456000);
    }

    @Test
    void evaluateBudgetById_budgetLimitReduced_spendingUnchanged_triggersNewAlerts() {
        budget.setMonthlyLimit(new BigDecimal("5000.00"), LocalDateTime.now());
        budget.setLastEvaluatedTotal(new BigDecimal("4500.00"));
        budget.setLastEvaluatedAt(LocalDateTime.of(2026, 11, 20, 10, 0));

        when(budgetRepository.findByIdForUpdate(budgetId.toString()))
                .thenReturn(Optional.of(budget));
        when(alertRepository.findAlertTypesByBudgetId(budgetId.toString()))
                .thenReturn(Collections.emptySet());
        when(alertRepository.save(any(Alert.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        List<Alert> alerts = service.evaluateBudgetById(
                budgetId, new BigDecimal("4500.00"), LocalDateTime.of(2026, 11, 20, 10, 0), true);

        assertThat(alerts).extracting(Alert::getAlertType)
                .containsExactly(AlertType.THRESHOLD_50, AlertType.THRESHOLD_80);
    }

    @Test
    void evaluateBudgetById_staleReconciliation_doesNotOverwriteNewerAcceptedState() {
        LocalDateTime acceptedTime = LocalDateTime.of(2026, 11, 20, 12, 0);
        budget.setLastEvaluatedAt(acceptedTime);
        budget.setLastEvaluatedTotal(new BigDecimal("8000.00"));

        when(budgetRepository.findByIdForUpdate(budgetId.toString()))
                .thenReturn(Optional.of(budget));

        // Reconcile with older spending snapshot (3000 at 10:00)
        LocalDateTime olderTime = LocalDateTime.of(2026, 11, 20, 10, 0);
        List<Alert> alerts = service.evaluateBudgetById(
                budgetId, new BigDecimal("3000.00"), olderTime, false);

        assertThat(alerts).isEmpty();
        assertThat(budget.getLastEvaluatedAt()).isEqualTo(acceptedTime);
        assertThat(budget.getLastEvaluatedTotal()).isEqualByComparingTo("8000.00");
    }
}
