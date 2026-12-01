package com.expensetracker.splittingservice.service;

import com.expensetracker.splittingservice.dto.AddMemberRequest;
import com.expensetracker.splittingservice.dto.CreateGroupRequest;
import com.expensetracker.splittingservice.dto.CreateSharedExpenseRequest;
import com.expensetracker.splittingservice.dto.GroupBalancesResponse;
import com.expensetracker.splittingservice.dto.GroupDetailsResponse;
import com.expensetracker.splittingservice.dto.GroupResponse;
import com.expensetracker.splittingservice.dto.SettlementResponse;
import com.expensetracker.splittingservice.dto.SharedExpenseResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

public interface GroupService {

    GroupDetailsResponse createGroup(CreateGroupRequest request, Jwt jwt);

    List<GroupResponse> getUserGroups(Jwt jwt);

    GroupDetailsResponse getGroupDetails(UUID groupId, Jwt jwt);

    GroupDetailsResponse addMember(UUID groupId, AddMemberRequest request, Jwt jwt);

    SharedExpenseResponse createSharedExpense(UUID groupId, CreateSharedExpenseRequest request, Jwt jwt);

    List<SharedExpenseResponse> getGroupExpenses(UUID groupId, Jwt jwt);

    GroupBalancesResponse getGroupBalances(UUID groupId, Jwt jwt);

    List<SettlementResponse> getGroupSettlements(UUID groupId, Jwt jwt);
}
