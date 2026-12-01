package com.expensetracker.alertservice.service;

import com.expensetracker.alertservice.dto.CreateBudgetRequest;
import com.expensetracker.alertservice.entity.Budget;
import com.expensetracker.alertservice.exception.AccessDeniedException;
import com.expensetracker.alertservice.exception.ResourceNotFoundException;
import com.expensetracker.alertservice.repository.BudgetRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BudgetPersistenceService {

    private final BudgetRepository budgetRepository;
    private final AlertEvaluationService alertEvaluationService;
    private final Clock clock;

    public BudgetPersistenceService(
            BudgetRepository budgetRepository,
            AlertEvaluationService alertEvaluationService,
            Clock clock) {
        this.budgetRepository = budgetRepository;
        this.alertEvaluationService = alertEvaluationService;
        this.clock = clock;
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Budget saveNewBudgetWithInitialAlerts(
            UUID userId,
            CreateBudgetRequest request,
            BigDecimal currentSpent,
            LocalDateTime evaluatedAt) {
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
        LocalDateTime normalizedEvaluatedAt = evaluatedAt.truncatedTo(ChronoUnit.MICROS);

        Budget budget = new Budget(
                UUID.randomUUID(),
                userId,
                request.category(),
                request.monthlyLimit().setScale(2, RoundingMode.UNNECESSARY),
                request.month(),
                now
        );
        budget.setLastEvaluatedTotal(currentSpent.setScale(2, RoundingMode.HALF_UP));
        budget.setLastEvaluatedAt(normalizedEvaluatedAt);

        Budget saved = budgetRepository.save(budget);

        // Evaluate initial alerts under write transaction (forceReevaluate = true for initial budget creation)
        alertEvaluationService.evaluateBudgetById(saved.getId(), currentSpent, normalizedEvaluatedAt, true);

        return saved;
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Budget executeUpdateWithReevaluation(
            UUID userId,
            UUID budgetId,
            BigDecimal newLimit,
            BigDecimal currentSpent,
            LocalDateTime evaluatedAt) {
        Budget budget = budgetRepository.findByIdForUpdate(budgetId.toString())
                .orElseThrow(() -> new ResourceNotFoundException("Budget not found with id: " + budgetId));

        if (!budget.getUserId().equals(userId)) {
            throw new AccessDeniedException("User does not own budget with id: " + budgetId);
        }

        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
        LocalDateTime normalizedEvaluatedAt = evaluatedAt.truncatedTo(ChronoUnit.MICROS);

        budget.setMonthlyLimit(newLimit.setScale(2, RoundingMode.UNNECESSARY), now);

        // Re-evaluate thresholds under lock against latest accepted spending snapshot
        alertEvaluationService.evaluateBudgetById(budget.getId(), currentSpent, normalizedEvaluatedAt, true);

        return budgetRepository.save(budget);
    }

    @Transactional
    public void deleteBudget(UUID userId, UUID budgetId) {
        Budget budget = budgetRepository.findByIdForUpdate(budgetId.toString())
                .orElseThrow(() -> new ResourceNotFoundException("Budget not found with id: " + budgetId));

        if (!budget.getUserId().equals(userId)) {
            throw new AccessDeniedException("User does not own budget with id: " + budgetId);
        }

        budgetRepository.delete(budget);
    }
}
