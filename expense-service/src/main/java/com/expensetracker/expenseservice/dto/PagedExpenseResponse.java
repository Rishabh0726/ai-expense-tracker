package com.expensetracker.expenseservice.dto;

import java.util.List;

public record PagedExpenseResponse(
        List<ExpenseResponse> content,
        long totalElements,
        int totalPages,
        int currentPage
) {
}
