package com.expensetracker.alertservice.controller;

import com.expensetracker.alertservice.dto.BudgetResponse;
import com.expensetracker.alertservice.dto.CreateBudgetRequest;
import com.expensetracker.alertservice.dto.UpdateBudgetRequest;
import com.expensetracker.alertservice.exception.InvalidRequestException;
import com.expensetracker.alertservice.service.BudgetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/budgets")
@Tag(name = "Budgets", description = "Budget management and limit tracking operations")
@SecurityRequirement(name = "bearerAuth")
public class BudgetController {

    private final BudgetService budgetService;

    public BudgetController(BudgetService budgetService) {
        this.budgetService = budgetService;
    }

    @PostMapping
    @Operation(summary = "Create a budget", description = "Creates a monthly budget limit for a category and retrieves committed spending")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Budget created successfully"),
            @ApiResponse(responseCode = "400", description = "Validation error or invalid request"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT"),
            @ApiResponse(responseCode = "409", description = "Conflict - budget already exists for category and month"),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream Expense Service error"),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - downstream Expense Service network failure")
    })
    public ResponseEntity<BudgetResponse> createBudget(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateBudgetRequest request) {
        UUID userId = extractUserId(jwt);
        BudgetResponse response = budgetService.createBudget(userId, request, jwt);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    @Operation(summary = "List budgets", description = "Retrieves all budgets for the authenticated user, optionally filtered by month")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Budgets retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid month format"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT"),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream Expense Service error"),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - downstream Expense Service network failure")
    })
    public ResponseEntity<List<BudgetResponse>> getBudgets(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Month in YYYY-MM format") @RequestParam(required = false) String month) {
        UUID userId = extractUserId(jwt);
        List<BudgetResponse> responses = budgetService.getBudgets(userId, month, jwt);
        return ResponseEntity.ok(responses);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update budget limit", description = "Updates the monthly limit of an owned budget")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Budget updated successfully"),
            @ApiResponse(responseCode = "400", description = "Validation error or invalid limit"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Forbidden - user does not own the budget"),
            @ApiResponse(responseCode = "404", description = "Budget not found"),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream Expense Service error"),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - downstream Expense Service network failure")
    })
    public ResponseEntity<BudgetResponse> updateBudget(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateBudgetRequest request) {
        UUID userId = extractUserId(jwt);
        BudgetResponse response = budgetService.updateBudget(userId, id, request, jwt);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete budget", description = "Deletes an owned budget and its associated alerts")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Budget deleted successfully"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Forbidden - user does not own the budget"),
            @ApiResponse(responseCode = "404", description = "Budget not found")
    })
    public ResponseEntity<Void> deleteBudget(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id) {
        UUID userId = extractUserId(jwt);
        budgetService.deleteBudget(userId, id);
        return ResponseEntity.noContent().build();
    }

    private UUID extractUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new InvalidRequestException("Authenticated JWT subject is missing");
        }
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("Invalid user ID in JWT subject");
        }
    }
}
