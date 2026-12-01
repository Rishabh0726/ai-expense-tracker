package com.expensetracker.alertservice.service;

import com.expensetracker.alertservice.client.ExpenseServiceClient;
import com.expensetracker.alertservice.dto.BudgetResponse;
import com.expensetracker.alertservice.dto.CategoryTotalResponse;
import com.expensetracker.alertservice.dto.CreateBudgetRequest;
import com.expensetracker.alertservice.dto.UpdateBudgetRequest;
import com.expensetracker.alertservice.entity.Budget;
import com.expensetracker.alertservice.exception.AccessDeniedException;
import com.expensetracker.alertservice.exception.DuplicateResourceException;
import com.expensetracker.alertservice.exception.InvalidRequestException;
import com.expensetracker.alertservice.exception.ResourceNotFoundException;
import com.expensetracker.alertservice.repository.BudgetRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class BudgetService {

    private static final Logger log = LoggerFactory.getLogger(BudgetService.class);

    private final BudgetRepository budgetRepository;
    private final ExpenseServiceClient expenseServiceClient;
    private final BudgetPersistenceService budgetPersistenceService;
    private final AlertEvaluationService alertEvaluationService;
    private final Clock clock;

    public BudgetService(
            BudgetRepository budgetRepository,
            ExpenseServiceClient expenseServiceClient,
            BudgetPersistenceService budgetPersistenceService,
            AlertEvaluationService alertEvaluationService,
            Clock clock) {
        this.budgetRepository = budgetRepository;
        this.expenseServiceClient = expenseServiceClient;
        this.budgetPersistenceService = budgetPersistenceService;
        this.alertEvaluationService = alertEvaluationService;
        this.clock = clock;
    }

    /**
     * Corrected budget creation sequence:
     * 1. Validate request
     * 2. Check for duplicate in repository
     * 3. Fetch current spending from Expense Service (OUTSIDE write transaction)
     * 4. Call BudgetPersistenceService proxy for atomic write transaction
     */
    public BudgetResponse createBudget(UUID userId, CreateBudgetRequest request, Jwt jwt) {
        if (userId == null) {
            throw new InvalidRequestException("User ID is required");
        }
        if (request == null) {
            throw new InvalidRequestException("Request body is required");
        }
        validateMonth(request.month());
        validateAmount(request.monthlyLimit());

        if (budgetRepository.existsByUserIdAndCategoryAndMonth(userId.toString(), request.category(), request.month())) {
            throw new DuplicateResourceException(String.format("Budget already exists for category %s and month %s",
                    request.category(), request.month()));
        }

        // Fetch current spent OUTSIDE write transaction before saving budget
        CategoryTotalResponse totalResponse = expenseServiceClient.getCategoryTotal(
                userId, request.category(), request.month(), jwt);
        BigDecimal currentSpent = totalResponse.totalSpent().setScale(2, RoundingMode.HALF_UP);
        LocalDateTime evaluatedAt = totalResponse.evaluatedAt() != null ? totalResponse.evaluatedAt() : LocalDateTime.now(clock);

        // Atomic budget and initial alert persistence via Spring transactional proxy
        Budget savedBudget;
        try {
            savedBudget = budgetPersistenceService.saveNewBudgetWithInitialAlerts(userId, request, currentSpent, evaluatedAt);
        } catch (DataIntegrityViolationException ex) {
            if (isBudgetDuplicateConstraint(ex)) {
                log.warn("Database unique constraint caught for user {} category {} month {}", userId, request.category(), request.month());
                throw new DuplicateResourceException(String.format("Budget already exists for category %s and month %s",
                        request.category(), request.month()));
            }
            throw ex;
        }

        return toResponse(savedBudget, currentSpent, evaluatedAt);
    }

    /**
     * Corrected budget update sequence:
     * 1. Validate ownership before network call
     * 2. Fetch current spending from Expense Service OUTSIDE write transaction
     * 3. Call BudgetPersistenceService proxy for atomic write transaction under pessimistic lock
     */
    public BudgetResponse updateBudget(UUID userId, UUID budgetId, UpdateBudgetRequest request, Jwt jwt) {
        if (userId == null) {
            throw new InvalidRequestException("User ID is required");
        }
        if (budgetId == null) {
            throw new InvalidRequestException("Budget ID is required");
        }
        if (request == null) {
            throw new InvalidRequestException("Request body is required");
        }
        validateAmount(request.monthlyLimit());

        Budget budget = budgetRepository.findById(budgetId.toString())
                .orElseThrow(() -> new ResourceNotFoundException("Budget not found with id: " + budgetId));

        if (!budget.getUserId().equals(userId)) {
            throw new AccessDeniedException("User does not own budget with id: " + budgetId);
        }

        // Fetch current spent OUTSIDE write transaction
        CategoryTotalResponse totalResponse = expenseServiceClient.getCategoryTotal(
                userId, budget.getCategory(), budget.getMonth(), jwt);
        BigDecimal currentSpent = totalResponse.totalSpent().setScale(2, RoundingMode.HALF_UP);
        LocalDateTime evaluatedAt = totalResponse.evaluatedAt() != null ? totalResponse.evaluatedAt() : LocalDateTime.now(clock);

        // Atomic update and threshold re-evaluation with pessimistic write lock via proxy
        Budget updatedBudget = budgetPersistenceService.executeUpdateWithReevaluation(
                userId, budgetId, request.monthlyLimit(), currentSpent, evaluatedAt);

        return toResponse(updatedBudget, currentSpent, evaluatedAt);
    }

    public List<BudgetResponse> getBudgets(UUID userId, String month, Jwt jwt) {
        if (userId == null) {
            throw new InvalidRequestException("User ID is required");
        }
        if (month != null && !month.isBlank()) {
            validateMonth(month);
        }

        List<Budget> budgets;
        if (month != null && !month.isBlank()) {
            budgets = budgetRepository.findAllByUserIdAndMonthOrderByCreatedAtDescIdDesc(userId.toString(), month);
        } else {
            budgets = budgetRepository.findAllByUserIdOrderByCreatedAtDescIdDesc(userId.toString());
        }

        List<BudgetResponse> responses = new ArrayList<>();
        for (Budget b : budgets) {
            CategoryTotalResponse totalResponse = expenseServiceClient.getCategoryTotal(userId, b.getCategory(), b.getMonth(), jwt);
            BigDecimal currentSpent = totalResponse.totalSpent().setScale(2, RoundingMode.HALF_UP);
            LocalDateTime evaluatedAt = totalResponse.evaluatedAt() != null ? totalResponse.evaluatedAt() : LocalDateTime.now(clock);

            // On-demand reconciliation of missing alerts (outside query)
            alertEvaluationService.evaluateBudgetById(b.getId(), currentSpent, evaluatedAt, false);

            responses.add(toResponse(b, currentSpent, evaluatedAt));
        }

        return responses;
    }

    public void deleteBudget(UUID userId, UUID budgetId) {
        if (userId == null) {
            throw new InvalidRequestException("User ID is required");
        }
        if (budgetId == null) {
            throw new InvalidRequestException("Budget ID is required");
        }

        budgetPersistenceService.deleteBudget(userId, budgetId);
    }

    private void validateMonth(String month) {
        if (month == null || month.isBlank()) {
            throw new InvalidRequestException("Month is required");
        }
        try {
            YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            throw new InvalidRequestException("Month must be in YYYY-MM format");
        }
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null) {
            throw new InvalidRequestException("Monthly limit is required");
        }
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidRequestException("Monthly limit must be greater than zero");
        }
        if (amount.scale() > 2) {
            throw new InvalidRequestException("Monthly limit cannot have more than 2 decimal places");
        }
    }

    private BudgetResponse toResponse(Budget budget, BigDecimal currentSpent, LocalDateTime evaluatedAt) {
        // Ensure public budget responses use the latest accepted snapshot based on timestamp ordering, not monetary amount
        BigDecimal spentToDisplay;
        if (currentSpent != null && evaluatedAt != null) {
            if (budget.getLastEvaluatedAt() == null || !evaluatedAt.isBefore(budget.getLastEvaluatedAt())) {
                // Incoming spending is newer or equal (or budget was not evaluated before): accept it
                spentToDisplay = currentSpent;
            } else {
                // Incoming spending is strictly older than budget's accepted snapshot: preserve accepted total
                spentToDisplay = budget.getLastEvaluatedTotal() != null
                        ? budget.getLastEvaluatedTotal()
                        : currentSpent;
            }
        } else if (currentSpent != null) {
            spentToDisplay = currentSpent;
        } else if (budget.getLastEvaluatedTotal() != null) {
            spentToDisplay = budget.getLastEvaluatedTotal();
        } else {
            spentToDisplay = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal percentageUsed;
        if (budget.getMonthlyLimit().compareTo(BigDecimal.ZERO) > 0) {
            percentageUsed = spentToDisplay
                    .multiply(BigDecimal.valueOf(100))
                    .divide(budget.getMonthlyLimit(), 2, RoundingMode.HALF_UP);
        } else {
            percentageUsed = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        return new BudgetResponse(
                budget.getId(),
                budget.getUserId(),
                budget.getCategory(),
                budget.getMonthlyLimit(),
                budget.getMonth(),
                spentToDisplay,
                percentageUsed,
                budget.getLastEvaluatedAt(),
                budget.getCreatedAt(),
                budget.getUpdatedAt()
        );
    }

    private boolean isBudgetDuplicateConstraint(DataIntegrityViolationException ex) {
        String msg = ex.getMessage();
        Throwable cause = ex.getRootCause();
        String rootMsg = cause != null ? cause.getMessage() : "";
        String combined = ((msg != null ? msg : "") + " " + (rootMsg != null ? rootMsg : "")).toLowerCase();
        return combined.contains("uk_budgets_user_category_month")
                || combined.contains("duplicate entry")
                || combined.contains("unique constraint");
    }
}
