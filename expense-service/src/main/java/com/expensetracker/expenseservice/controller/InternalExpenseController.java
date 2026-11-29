package com.expensetracker.expenseservice.controller;

import com.expensetracker.expenseservice.dto.CategoryTotalResponse;
import com.expensetracker.expenseservice.dto.ExpenseResponse;
import com.expensetracker.expenseservice.entity.ExpenseCategory;
import com.expensetracker.expenseservice.service.ExpenseService;
import io.swagger.v3.oas.annotations.Hidden;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/expenses")
@Hidden
public class InternalExpenseController {

    private final ExpenseService expenseService;

    public InternalExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @GetMapping("/user")
    public ResponseEntity<List<ExpenseResponse>> getInternalUserExpenses(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String month) {
        UUID userId = extractUserId(jwt);
        List<ExpenseResponse> expenses = expenseService.getInternalUserExpenses(userId, month);
        return ResponseEntity.ok(expenses);
    }

    @GetMapping("/category-total")
    public ResponseEntity<CategoryTotalResponse> getCategoryTotal(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam ExpenseCategory category,
            @RequestParam String month,
            @RequestParam(required = false) UUID userId) {
        UUID authenticatedUserId = extractUserId(jwt);
        if (userId != null && !userId.equals(authenticatedUserId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        CategoryTotalResponse totalResponse = expenseService.getCategoryTotal(authenticatedUserId, category, month);
        return ResponseEntity.ok(totalResponse);
    }

    private UUID extractUserId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
