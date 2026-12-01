package com.expensetracker.splittingservice.controller;

import com.expensetracker.splittingservice.dto.AddMemberRequest;
import com.expensetracker.splittingservice.dto.CreateGroupRequest;
import com.expensetracker.splittingservice.dto.CreateSharedExpenseRequest;
import com.expensetracker.splittingservice.dto.GroupBalancesResponse;
import com.expensetracker.splittingservice.dto.GroupDetailsResponse;
import com.expensetracker.splittingservice.dto.GroupResponse;
import com.expensetracker.splittingservice.dto.SettlementResponse;
import com.expensetracker.splittingservice.dto.SharedExpenseResponse;
import com.expensetracker.splittingservice.service.GroupService;
import io.swagger.v3.oas.annotations.Operation;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/groups")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Groups", description = "Group management and membership operations")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @PostMapping
    @Operation(summary = "Create a new group", description = "Creates a group and automatically adds the creator as the first member")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Group created successfully"),
            @ApiResponse(responseCode = "400", description = "Validation error or invalid request"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT"),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream User Service failure"),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - downstream User Service network error")
    })
    public ResponseEntity<GroupDetailsResponse> createGroup(
            @Valid @RequestBody CreateGroupRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        GroupDetailsResponse response = groupService.createGroup(request, jwt);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    @Operation(summary = "List groups for current user", description = "Returns all groups that the authenticated user belongs to")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Groups retrieved successfully"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT")
    })
    public ResponseEntity<List<GroupResponse>> getUserGroups(
            @AuthenticationPrincipal Jwt jwt) {
        List<GroupResponse> groups = groupService.getUserGroups(jwt);
        return ResponseEntity.ok(groups);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get group details", description = "Returns group details and member list for members of the group")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Group details retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid UUID format"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller is not a member of the group"),
            @ApiResponse(responseCode = "404", description = "Group not found"),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream User Service failure"),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - downstream User Service network error")
    })
    public ResponseEntity<GroupDetailsResponse> getGroupDetails(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt) {
        GroupDetailsResponse response = groupService.getGroupDetails(id, jwt);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/members")
    @Operation(summary = "Add member to group", description = "Adds a valid platform user to the group; only the group creator can add members")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Member added successfully"),
            @ApiResponse(responseCode = "400", description = "Validation error or invalid request"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Forbidden - only group creator can add members"),
            @ApiResponse(responseCode = "404", description = "Group or user not found"),
            @ApiResponse(responseCode = "409", description = "Conflict - user is already a member of this group"),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream User Service failure"),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - downstream User Service network error")
    })
    public ResponseEntity<GroupDetailsResponse> addMember(
            @PathVariable UUID id,
            @Valid @RequestBody AddMemberRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        GroupDetailsResponse response = groupService.addMember(id, request, jwt);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/{id}/expenses")
    @Operation(summary = "Record a shared expense", description = "Creates a shared expense and calculates exact integer-paise equal splits among participants")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Shared expense created successfully"),
            @ApiResponse(responseCode = "400", description = "Validation error or invalid request parameters"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller is not a group member or cannot record for another payer"),
            @ApiResponse(responseCode = "404", description = "Group not found")
    })
    public ResponseEntity<SharedExpenseResponse> createSharedExpense(
            @PathVariable UUID id,
            @Valid @RequestBody CreateSharedExpenseRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        SharedExpenseResponse response = groupService.createSharedExpense(id, request, jwt);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id}/expenses")
    @Operation(summary = "List shared expenses in group", description = "Returns all shared expenses and participant splits for group members")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Shared expenses retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid UUID format"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller is not a member of the group"),
            @ApiResponse(responseCode = "404", description = "Group not found")
    })
    public ResponseEntity<List<SharedExpenseResponse>> getGroupExpenses(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt) {
        List<SharedExpenseResponse> response = groupService.getGroupExpenses(id, jwt);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}/balances")
    @Operation(summary = "Get group balances", description = "Returns net balances per member and simplified settlement suggestions")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Group balances retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid UUID format"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller is not a member of the group"),
            @ApiResponse(responseCode = "404", description = "Group not found"),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream User Service failure"),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - downstream User Service network error")
    })
    public ResponseEntity<GroupBalancesResponse> getGroupBalances(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt) {
        GroupBalancesResponse response = groupService.getGroupBalances(id, jwt);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}/settlements")
    @Operation(summary = "Get group settlement suggestions", description = "Returns simplified debt minimization settlement suggestions")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Settlement suggestions retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid UUID format"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - missing or invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller is not a member of the group"),
            @ApiResponse(responseCode = "404", description = "Group not found"),
            @ApiResponse(responseCode = "502", description = "Bad Gateway - downstream User Service failure"),
            @ApiResponse(responseCode = "503", description = "Service Unavailable - downstream User Service network error")
    })
    public ResponseEntity<List<SettlementResponse>> getGroupSettlements(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt) {
        List<SettlementResponse> response = groupService.getGroupSettlements(id, jwt);
        return ResponseEntity.ok(response);
    }
}
