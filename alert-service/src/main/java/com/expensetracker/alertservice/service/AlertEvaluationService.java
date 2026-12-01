package com.expensetracker.alertservice.service;

import com.expensetracker.alertservice.entity.Alert;
import com.expensetracker.alertservice.entity.AlertType;
import com.expensetracker.alertservice.entity.Budget;
import com.expensetracker.alertservice.entity.ExpenseCategory;
import com.expensetracker.alertservice.repository.AlertRepository;
import com.expensetracker.alertservice.repository.BudgetRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AlertEvaluationService {

    private static final Logger log = LoggerFactory.getLogger(AlertEvaluationService.class);

    private final BudgetRepository budgetRepository;
    private final AlertRepository alertRepository;
    private final Clock clock;

    public AlertEvaluationService(
            BudgetRepository budgetRepository,
            AlertRepository alertRepository,
            Clock clock) {
        this.budgetRepository = budgetRepository;
        this.alertRepository = alertRepository;
        this.clock = clock;
    }

    /**
     * Evaluates thresholds for an incoming push or reconciliation event matching (userId, category, month).
     * If no budget exists, returns empty list without error (harmless no-op).
     */
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public List<Alert> evaluateCommittedTotal(
            UUID userId,
            ExpenseCategory category,
            String month,
            BigDecimal committedTotal,
            LocalDateTime evaluatedAt) {
        if (userId == null || category == null || month == null || committedTotal == null || evaluatedAt == null) {
            return Collections.emptyList();
        }

        Optional<Budget> budgetOpt = budgetRepository.findByUserIdAndCategoryAndMonthForUpdate(
                userId.toString(), category, month);

        if (budgetOpt.isEmpty()) {
            log.info("No matching budget found for evaluation: userId={}, category={}, month={}", userId, category, month);
            return Collections.emptyList();
        }

        Budget budget = budgetOpt.get();
        return evaluateBudgetInternal(budget, committedTotal, evaluatedAt, false);
    }

    /**
     * Evaluates thresholds for an existing budget locked by ID.
     * Used during budget limit updates and creation.
     */
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public List<Alert> evaluateBudgetById(
            UUID budgetId,
            BigDecimal committedTotal,
            LocalDateTime evaluatedAt,
            boolean forceReevaluate) {
        Budget budget = budgetRepository.findByIdForUpdate(budgetId.toString())
                .orElse(null);
        if (budget == null) {
            return Collections.emptyList();
        }
        return evaluateBudgetInternal(budget, committedTotal, evaluatedAt, forceReevaluate);
    }

    private List<Alert> evaluateBudgetInternal(
            Budget budget,
            BigDecimal committedTotal,
            LocalDateTime evaluatedAt,
            boolean forceReevaluate) {

        LocalDateTime normalizedEvaluatedAt = evaluatedAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        BigDecimal normalizedIncomingTotal = committedTotal.setScale(2, java.math.RoundingMode.HALF_UP);

        BigDecimal spendingToEvaluate;

        if (budget.getLastEvaluatedAt() != null) {
            LocalDateTime lastEvaluatedAt = budget.getLastEvaluatedAt();

            if (!forceReevaluate) {
                // Approved stale-event policy for ordinary evaluations:
                // - Older snapshots are ignored
                // - Equal timestamps do not trigger ordinary duplicate evaluation
                // - lastEvaluatedAt never regresses
                if (!normalizedEvaluatedAt.isAfter(lastEvaluatedAt)) {
                    log.info("Ignoring stale or equal evaluation for budget {}: incoming={}, lastAccepted={}",
                            budget.getId(), normalizedEvaluatedAt, lastEvaluatedAt);
                    return Collections.emptyList();
                }

                // Strictly newer snapshot accepted
                budget.setLastEvaluatedAt(normalizedEvaluatedAt);
                budget.setLastEvaluatedTotal(normalizedIncomingTotal);
                budgetRepository.save(budget);
                spendingToEvaluate = normalizedIncomingTotal;
            } else {
                // Budget limit change or creation reevaluation:
                // If fetched spending is strictly newer than accepted snapshot, advance state
                if (normalizedEvaluatedAt.isAfter(lastEvaluatedAt)) {
                    budget.setLastEvaluatedAt(normalizedEvaluatedAt);
                    budget.setLastEvaluatedTotal(normalizedIncomingTotal);
                    budgetRepository.save(budget);
                    spendingToEvaluate = normalizedIncomingTotal;
                } else {
                    // Do not reevaluate a modified budget limit against an older spending snapshot
                    // when a newer snapshot has already been accepted!
                    spendingToEvaluate = budget.getLastEvaluatedTotal() != null
                            ? budget.getLastEvaluatedTotal()
                            : normalizedIncomingTotal;
                }
            }
        } else {
            budget.setLastEvaluatedAt(normalizedEvaluatedAt);
            budget.setLastEvaluatedTotal(normalizedIncomingTotal);
            budgetRepository.save(budget);
            spendingToEvaluate = normalizedIncomingTotal;
        }

        // Retrieve existing alert types for this budget (serialized under pessimistic lock)
        Set<AlertType> existingAlertTypes = alertRepository.findAlertTypesByBudgetId(budget.getId().toString());

        // Determine newly eligible threshold alerts
        List<AlertType> newAlertTypes = ThresholdCalculator.determineNewAlerts(
                spendingToEvaluate, budget.getMonthlyLimit(), existingAlertTypes);

        if (newAlertTypes.isEmpty()) {
            return Collections.emptyList();
        }

        List<Alert> createdAlerts = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);

        for (AlertType alertType : newAlertTypes) {
            String message = ThresholdCalculator.buildAlertMessage(
                    alertType, budget.getCategory().name(), budget.getMonth(), budget.getMonthlyLimit());

            Alert alert = new Alert(
                    UUID.randomUUID(),
                    budget.getUserId(),
                    budget,
                    message,
                    alertType,
                    now
            );

            Alert saved = alertRepository.save(alert);
            createdAlerts.add(saved);
            log.info("Generated alert {} for budget {} user {} alertType {}",
                    saved.getId(), budget.getId(), budget.getUserId(), alertType);
        }

        return createdAlerts;
    }
}
