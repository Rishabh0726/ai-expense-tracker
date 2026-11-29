package com.expensetracker.expenseservice.service;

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
import com.expensetracker.expenseservice.service.ExpensePersistenceService.PersistedExpenseResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExpenseServiceImpl implements ExpenseService {

    private static final Logger log = LoggerFactory.getLogger(ExpenseServiceImpl.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final ExpenseRepository expenseRepository;
    private final ExpensePersistenceService persistenceService;
    private final AlertServiceClient alertServiceClient;
    private final ExpenseMapper expenseMapper;

    public ExpenseServiceImpl(
            ExpenseRepository expenseRepository,
            ExpensePersistenceService persistenceService,
            AlertServiceClient alertServiceClient,
            ExpenseMapper expenseMapper) {
        this.expenseRepository = expenseRepository;
        this.persistenceService = persistenceService;
        this.alertServiceClient = alertServiceClient;
        this.expenseMapper = expenseMapper;
    }

    @Override
    public ExpenseResponse createExpense(UUID userId, ExpenseRequest request) {
        PersistedExpenseResult result = persistenceService.createAndComputeScopes(userId, request);
        log.info("Expense created: id={}, userId={}", result.response().id(), userId);
        notifyAlertService(result.affectedScopes());
        return result.response();
    }

    @Override
    @Transactional(readOnly = true)
    public PagedExpenseResponse getExpenses(UUID userId, int page, int size) {
        if (page < 0 || size <= 0 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("Invalid pagination parameters: page >= 0 and 1 <= size <= 100");
        }
        Page<ExpenseResponse> result = expenseRepository
                .findByUserIdOrderByExpenseDateDescCreatedAtDesc(userId, PageRequest.of(page, size))
                .map(expenseMapper::toResponse);
        return new PagedExpenseResponse(
                result.getContent(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.getNumber()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public ExpenseResponse getExpenseById(UUID userId, UUID expenseId) {
        Expense expense = expenseRepository.findByIdAndUserId(expenseId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
        return expenseMapper.toResponse(expense);
    }

    @Override
    public ExpenseResponse updateExpense(UUID userId, UUID expenseId, ExpenseRequest request) {
        PersistedExpenseResult result = persistenceService.updateAndComputeScopes(userId, expenseId, request);
        log.info("Expense updated: id={}, userId={}", expenseId, userId);
        notifyAlertService(result.affectedScopes());
        return result.response();
    }

    @Override
    public void deleteExpense(UUID userId, UUID expenseId) {
        List<AlertEvaluationRequest> scopes = persistenceService.deleteAndComputeScopes(userId, expenseId);
        log.info("Expense deleted: id={}, userId={}", expenseId, userId);
        notifyAlertService(scopes);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ExpenseResponse> getExpensesByCategory(UUID userId, ExpenseCategory category) {
        return expenseRepository.findByUserIdAndCategoryOrderByExpenseDateDescCreatedAtDesc(userId, category)
                .stream()
                .map(expenseMapper::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ExpenseResponse> getExpensesByMonth(UUID userId, String month) {
        YearMonth yearMonth = parseYearMonth(month);
        LocalDate start = yearMonth.atDay(1);
        LocalDate endExclusive = yearMonth.plusMonths(1).atDay(1);
        return expenseRepository
                .findByUserIdAndExpenseDateGreaterThanEqualAndExpenseDateLessThanOrderByExpenseDateDescCreatedAtDesc(
                        userId, start, endExclusive)
                .stream()
                .map(expenseMapper::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ExpenseResponse> getInternalUserExpenses(UUID userId, String month) {
        if (month != null && !month.isBlank()) {
            return getExpensesByMonth(userId, month);
        }
        return expenseRepository.findByUserIdOrderByExpenseDateDescCreatedAtDesc(userId)
                .stream()
                .map(expenseMapper::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CategoryTotalResponse getCategoryTotal(UUID userId, ExpenseCategory category, String month) {
        YearMonth yearMonth = parseYearMonth(month);
        LocalDate start = yearMonth.atDay(1);
        LocalDate endExclusive = yearMonth.plusMonths(1).atDay(1);
        BigDecimal total = expenseRepository.sumAmountByUserIdAndCategoryAndDateRange(
                userId, category, start, endExclusive);
        return new CategoryTotalResponse(
                userId,
                category,
                yearMonth.toString(),
                total != null ? total : BigDecimal.ZERO,
                LocalDateTime.now(ZoneOffset.UTC)
        );
    }

    private YearMonth parseYearMonth(String month) {
        if (month == null || !month.matches("^\\d{4}-\\d{2}$")) {
            throw new InvalidRequestException("Month must be in YYYY-MM format");
        }
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException ex) {
            throw new InvalidRequestException("Invalid month value: " + month);
        }
    }

    private void notifyAlertService(List<AlertEvaluationRequest> scopes) {
        for (AlertEvaluationRequest evaluation : scopes) {
            try {
                alertServiceClient.evaluateBudget(evaluation);
            } catch (Exception ex) {
                log.warn("Failed to notify alert service for scope (category={}, month={}): {}",
                        evaluation.category(), evaluation.month(), ex.getMessage());
            }
        }
    }
}
