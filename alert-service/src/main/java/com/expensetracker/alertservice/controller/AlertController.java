package com.expensetracker.alertservice.controller;

import com.expensetracker.alertservice.dto.AlertResponse;
import com.expensetracker.alertservice.exception.InvalidRequestException;
import com.expensetracker.alertservice.service.AlertService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/alerts")
@Tag(name = "Alerts", description = "Threshold alert notifications and read status operations")
@SecurityRequirement(name = "bearerAuth")
public class AlertController {

    private final AlertService alertService;

    public AlertController(AlertService alertService) {
        this.alertService = alertService;
    }

    @GetMapping
    @Operation(summary = "List alerts", description = "Retrieves threshold alert notifications for the authenticated user")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Alerts retrieved successfully"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT")
    })
    public ResponseEntity<List<AlertResponse>> getAlerts(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Filter only unread alerts") @RequestParam(defaultValue = "false") boolean unreadOnly) {
        UUID userId = extractUserId(jwt);
        List<AlertResponse> alerts = alertService.getAlerts(userId, unreadOnly);
        return ResponseEntity.ok(alerts);
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Mark alert as read", description = "Updates read status for an owned threshold alert")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Alert marked as read successfully"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Forbidden - user does not own alert"),
            @ApiResponse(responseCode = "404", description = "Alert not found")
    })
    public ResponseEntity<AlertResponse> markAlertAsRead(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id) {
        UUID userId = extractUserId(jwt);
        AlertResponse response = alertService.markAlertAsRead(userId, id);
        return ResponseEntity.ok(response);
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
