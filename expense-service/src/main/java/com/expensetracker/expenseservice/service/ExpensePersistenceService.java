package com.expensetracker.expenseservice.service;

import com.expensetracker.expenseservice.dto.AlertEvaluationRequest;
import com.expensetracker.expenseservice.dto.ExpenseRequest;
import com.expensetracker.expenseservice.dto.ExpenseResponse;
import com.expensetracker.expenseservice.entity.Expense;
import com.expensetracker.expenseservice.entity.ExpenseCategory;
import com.expensetracker.expenseservice.exception.ResourceNotFoundException;
import com.expensetracker.expenseservice.mapper.ExpenseMapper;
import com.expensetracker.expenseservice.repository.ExpenseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExpensePersistenceService {

    public record PersistedExpenseResult(
            ExpenseResponse response,
            List<AlertEvaluationRequest> affectedScopes
    ) {
    }

    private record ScopeKey(ExpenseCategory category, YearMonth month) {
    }

    private final ExpenseRepository expenseRepository;
    private final ExpenseMapper expenseMapper;

    public ExpensePersistenceService(ExpenseRepository expenseRepository, ExpenseMapper expenseMapper) {
        this.expenseRepository = expenseRepository;
        this.expenseMapper = expenseMapper;
    }

    @Transactional
    public PersistedExpenseResult createAndComputeScopes(UUID userId, ExpenseRequest request) {
        Expense expense = new Expense(
                userId,
                request.title().trim(),
                request.amount(),
                request.category(),
                normalizeDescription(request.description()),
                request.expenseDate()
        );
        Expense saved = expenseRepository.saveAndFlush(expense);
        ScopeKey scope = new ScopeKey(saved.getCategory(), YearMonth.from(saved.getExpenseDate()));
        List<AlertEvaluationRequest> evaluations = buildEvaluations(userId, List.of(scope));
        return new PersistedExpenseResult(expenseMapper.toResponse(saved), evaluations);
    }

    @Transactional
    public PersistedExpenseResult updateAndComputeScopes(UUID userId, UUID expenseId, ExpenseRequest request) {
        Expense expense = expenseRepository.findByIdAndUserId(expenseId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));

        ScopeKey oldScope = new ScopeKey(expense.getCategory(), YearMonth.from(expense.getExpenseDate()));

        expense.setTitle(request.title().trim());
        expense.setAmount(request.amount());
        expense.setCategory(request.category());
        expense.setDescription(normalizeDescription(request.description()));
        expense.setExpenseDate(request.expenseDate());

        Expense updated = expenseRepository.saveAndFlush(expense);
        ScopeKey newScope = new ScopeKey(updated.getCategory(), YearMonth.from(updated.getExpenseDate()));

        Set<ScopeKey> affected = new LinkedHashSet<>();
        affected.add(oldScope);
        affected.add(newScope);

        return new PersistedExpenseResult(expenseMapper.toResponse(updated), buildEvaluations(userId, affected));
    }

    @Transactional
    public List<AlertEvaluationRequest> deleteAndComputeScopes(UUID userId, UUID expenseId) {
        Expense expense = expenseRepository.findByIdAndUserId(expenseId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));

        ScopeKey scope = new ScopeKey(expense.getCategory(), YearMonth.from(expense.getExpenseDate()));
        expenseRepository.delete(expense);
        expenseRepository.flush();

        return buildEvaluations(userId, List.of(scope));
    }

    private List<AlertEvaluationRequest> buildEvaluations(UUID userId, Iterable<ScopeKey> scopes) {
        LocalDateTime evaluatedAt = LocalDateTime.now(ZoneOffset.UTC);
        List<AlertEvaluationRequest> result = new ArrayList<>();
        for (ScopeKey scope : scopes) {
            LocalDate start = scope.month().atDay(1);
            LocalDate endExclusive = scope.month().plusMonths(1).atDay(1);
            BigDecimal total = expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(
                    userId, scope.category(), start, endExclusive);
            result.add(new AlertEvaluationRequest(
                    userId,
                    scope.category(),
                    scope.month().toString(),
                    total != null ? total : BigDecimal.ZERO,
                    evaluatedAt
            ));
        }
        return result;
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
