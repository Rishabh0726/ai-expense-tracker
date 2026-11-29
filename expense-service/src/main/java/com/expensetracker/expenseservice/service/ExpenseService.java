package com.expensetracker.expenseservice.service;

import com.expensetracker.expenseservice.dto.CategoryTotalResponse;
import com.expensetracker.expenseservice.dto.ExpenseRequest;
import com.expensetracker.expenseservice.dto.ExpenseResponse;
import com.expensetracker.expenseservice.dto.PagedExpenseResponse;
import com.expensetracker.expenseservice.entity.ExpenseCategory;
import java.util.List;
import java.util.UUID;

public interface ExpenseService {

    ExpenseResponse createExpense(UUID userId, ExpenseRequest request);

    PagedExpenseResponse getExpenses(UUID userId, int page, int size);

    ExpenseResponse getExpenseById(UUID userId, UUID expenseId);

    ExpenseResponse updateExpense(UUID userId, UUID expenseId, ExpenseRequest request);

    void deleteExpense(UUID userId, UUID expenseId);

    List<ExpenseResponse> getExpensesByCategory(UUID userId, ExpenseCategory category);

    List<ExpenseResponse> getExpensesByMonth(UUID userId, String month);

    List<ExpenseResponse> getInternalUserExpenses(UUID userId, String month);

    CategoryTotalResponse getCategoryTotal(UUID userId, ExpenseCategory category, String month);
}
