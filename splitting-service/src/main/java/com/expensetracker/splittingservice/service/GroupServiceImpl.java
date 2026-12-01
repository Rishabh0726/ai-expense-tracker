package com.expensetracker.splittingservice.service;

import com.expensetracker.splittingservice.client.PublicUserResponse;
import com.expensetracker.splittingservice.client.UserServiceClient;
import com.expensetracker.splittingservice.dto.AddMemberRequest;
import com.expensetracker.splittingservice.dto.CreateGroupRequest;
import com.expensetracker.splittingservice.dto.CreateSharedExpenseRequest;
import com.expensetracker.splittingservice.dto.GroupBalancesResponse;
import com.expensetracker.splittingservice.dto.GroupDetailsResponse;
import com.expensetracker.splittingservice.dto.GroupMemberResponse;
import com.expensetracker.splittingservice.dto.GroupResponse;
import com.expensetracker.splittingservice.dto.MemberBalanceResponse;
import com.expensetracker.splittingservice.dto.ParticipantSplit;
import com.expensetracker.splittingservice.dto.SettlementResponse;
import com.expensetracker.splittingservice.dto.SharedExpenseResponse;
import com.expensetracker.splittingservice.entity.ExpenseGroup;
import com.expensetracker.splittingservice.entity.ExpenseSplit;
import com.expensetracker.splittingservice.entity.GroupMember;
import com.expensetracker.splittingservice.entity.SharedExpense;
import com.expensetracker.splittingservice.exception.DuplicateResourceException;
import com.expensetracker.splittingservice.exception.ForbiddenException;
import com.expensetracker.splittingservice.exception.InvalidRequestException;
import com.expensetracker.splittingservice.exception.ResourceNotFoundException;
import com.expensetracker.splittingservice.mapper.GroupMapper;
import com.expensetracker.splittingservice.repository.ExpenseSplitRepository;
import com.expensetracker.splittingservice.repository.GroupMemberRepository;
import com.expensetracker.splittingservice.repository.GroupRepository;
import com.expensetracker.splittingservice.repository.SharedExpenseRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class GroupServiceImpl implements GroupService {

    private final GroupRepository groupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final SharedExpenseRepository sharedExpenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final GroupPersistenceService groupPersistenceService;
    private final UserServiceClient userServiceClient;
    private final EqualSplitCalculator equalSplitCalculator;
    private final NetBalanceCalculator netBalanceCalculator;
    private final GreedySettlementCalculator greedySettlementCalculator;
    private final Clock clock;

    public GroupServiceImpl(
            GroupRepository groupRepository,
            GroupMemberRepository groupMemberRepository,
            SharedExpenseRepository sharedExpenseRepository,
            ExpenseSplitRepository expenseSplitRepository,
            GroupPersistenceService groupPersistenceService,
            UserServiceClient userServiceClient,
            EqualSplitCalculator equalSplitCalculator,
            NetBalanceCalculator netBalanceCalculator,
            GreedySettlementCalculator greedySettlementCalculator,
            Clock clock) {
        this.groupRepository = groupRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.sharedExpenseRepository = sharedExpenseRepository;
        this.expenseSplitRepository = expenseSplitRepository;
        this.groupPersistenceService = groupPersistenceService;
        this.userServiceClient = userServiceClient;
        this.equalSplitCalculator = equalSplitCalculator;
        this.netBalanceCalculator = netBalanceCalculator;
        this.greedySettlementCalculator = greedySettlementCalculator;
        this.clock = clock;
    }

    @Override
    public GroupDetailsResponse createGroup(CreateGroupRequest request, Jwt jwt) {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new InvalidRequestException("Group name is required");
        }

        UUID creatorId = extractUserId(jwt);

        // Fetch creator's public profile outside database transaction
        PublicUserResponse creatorUser = userServiceClient.getUserById(creatorId, jwt);

        // Persist group and creator membership atomically inside short transaction
        ExpenseGroup savedGroup = groupPersistenceService.createGroupWithCreator(request.name(), creatorId, clock);

        GroupMemberResponse creatorMemberResponse = new GroupMemberResponse(
                creatorId,
                creatorUser.fullName(),
                savedGroup.getCreatedAt()
        );

        return GroupMapper.toGroupDetailsResponse(savedGroup, List.of(creatorMemberResponse));
    }

    @Override
    public List<GroupResponse> getUserGroups(Jwt jwt) {
        UUID userId = extractUserId(jwt);
        List<ExpenseGroup> groups = groupRepository.findAllByUserId(userId);
        return groups.stream()
                .map(GroupMapper::toGroupResponse)
                .toList();
    }

    @Override
    public GroupDetailsResponse getGroupDetails(UUID groupId, Jwt jwt) {
        if (groupId == null) {
            throw new InvalidRequestException("Group ID is required");
        }

        UUID userId = extractUserId(jwt);

        ExpenseGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found with id: " + groupId));

        if (!groupMemberRepository.existsByGroupIdAndUserId(groupId, userId)) {
            throw new ForbiddenException("Access denied: caller is not a member of this group");
        }

        List<GroupMember> members = groupMemberRepository.findByGroupIdOrderByJoinedAtAsc(groupId);

        // Retrieve member names via bounded N+1 user lookup across User Service
        List<GroupMemberResponse> memberResponses = new ArrayList<>(members.size());
        for (GroupMember member : members) {
            PublicUserResponse user = userServiceClient.getUserById(member.getUserId(), jwt);
            memberResponses.add(GroupMapper.toGroupMemberResponse(member, user.fullName()));
        }

        return GroupMapper.toGroupDetailsResponse(group, memberResponses);
    }

    @Override
    public GroupDetailsResponse addMember(UUID groupId, AddMemberRequest request, Jwt jwt) {
        if (groupId == null) {
            throw new InvalidRequestException("Group ID is required");
        }
        if (request == null || request.userId() == null) {
            throw new InvalidRequestException("User ID is required");
        }

        UUID callerId = extractUserId(jwt);
        UUID targetUserId = request.userId();

        ExpenseGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found with id: " + groupId));

        // Creator-only member addition policy per docs/api-contracts.md:547
        if (!group.getCreatedBy().equals(callerId)) {
            throw new ForbiddenException("Only the group creator can add members");
        }

        // Pre-check for duplicate membership before external lookup
        if (groupMemberRepository.existsByGroupIdAndUserId(groupId, targetUserId)) {
            throw new DuplicateResourceException("User is already a member of this group");
        }

        // Request-local map of resolved user full names to avoid redundant downstream lookups
        Map<UUID, String> resolvedNames = new HashMap<>();

        // Validate target user exists via User Service (performed outside database transaction)
        PublicUserResponse targetUser = userServiceClient.getUserById(targetUserId, jwt);
        resolvedNames.put(targetUserId, targetUser.fullName());

        // Persist member inside transaction with database unique constraint concurrency guard
        groupPersistenceService.addMember(groupId, targetUserId, clock);

        // Return updated group details with full member list
        List<GroupMember> updatedMembers = groupMemberRepository.findByGroupIdOrderByJoinedAtAsc(groupId);
        List<GroupMemberResponse> memberResponses = new ArrayList<>(updatedMembers.size());
        for (GroupMember member : updatedMembers) {
            String fullName = resolvedNames.get(member.getUserId());
            if (fullName == null) {
                PublicUserResponse user = userServiceClient.getUserById(member.getUserId(), jwt);
                fullName = user.fullName();
                resolvedNames.put(member.getUserId(), fullName);
            }
            memberResponses.add(GroupMapper.toGroupMemberResponse(member, fullName));
        }

        return GroupMapper.toGroupDetailsResponse(group, memberResponses);
    }

    @Override
    public SharedExpenseResponse createSharedExpense(UUID groupId, CreateSharedExpenseRequest request, Jwt jwt) {
        if (groupId == null) {
            throw new InvalidRequestException("Group ID is required");
        }
        if (request == null) {
            throw new InvalidRequestException("Request body is required");
        }
        if (request.title() == null || request.title().isBlank()) {
            throw new InvalidRequestException("Title is required");
        }
        if (request.totalAmount() == null) {
            throw new InvalidRequestException("Total amount is required");
        }
        if (request.expenseDate() == null) {
            throw new InvalidRequestException("Expense date is required");
        }
        if (request.participantIds() == null || request.participantIds().isEmpty()) {
            throw new InvalidRequestException("Participant IDs list cannot be empty");
        }

        UUID callerId = extractUserId(jwt);

        ExpenseGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found with id: " + groupId));

        // Authenticated caller must be a member of the group
        if (!groupMemberRepository.existsByGroupIdAndUserId(groupId, callerId)) {
            throw new ForbiddenException("Access denied: caller is not a member of this group");
        }

        // Payer identity verification: caller cannot impersonate another payer
        UUID paidBy = request.paidBy() != null ? request.paidBy() : callerId;
        if (!callerId.equals(paidBy)) {
            throw new ForbiddenException("Cannot record expense paid by another user");
        }

        // Check for null elements or duplicate participants
        Set<UUID> uniqueParticipants = new HashSet<>();
        for (UUID pid : request.participantIds()) {
            if (pid == null) {
                throw new InvalidRequestException("Participant ID cannot be null");
            }
            if (!uniqueParticipants.add(pid)) {
                throw new InvalidRequestException("Duplicate participant ID found: " + pid);
            }
        }

        // Validate that every participant is an established member of this group
        List<GroupMember> existingMembers = groupMemberRepository.findByGroupIdAndUserIdIn(groupId, uniqueParticipants);
        if (existingMembers.size() != uniqueParticipants.size()) {
            Set<UUID> existingMemberUserIds = existingMembers.stream()
                    .map(GroupMember::getUserId)
                    .collect(Collectors.toSet());
            UUID nonMemberId = uniqueParticipants.stream()
                    .filter(pid -> !existingMemberUserIds.contains(pid))
                    .findFirst()
                    .orElse(null);
            throw new InvalidRequestException("Participant is not a member of this group: " + nonMemberId);
        }

        // Calculate exact equal split using integer-paise math
        List<ParticipantSplit> splits = equalSplitCalculator.calculateEqualSplit(
                request.totalAmount(),
                request.participantIds()
        );

        // Atomically persist parent expense and all splits within one local transaction
        GroupPersistenceService.PersistedSharedExpense persisted = groupPersistenceService.createSharedExpenseWithSplits(
                groupId,
                paidBy,
                request.title(),
                request.totalAmount(),
                request.expenseDate(),
                splits,
                clock
        );

        return GroupMapper.toSharedExpenseResponse(persisted.expense(), persisted.splits());
    }

    @Override
    public List<SharedExpenseResponse> getGroupExpenses(UUID groupId, Jwt jwt) {
        if (groupId == null) {
            throw new InvalidRequestException("Group ID is required");
        }

        UUID callerId = extractUserId(jwt);

        ExpenseGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found with id: " + groupId));

        if (!groupMemberRepository.existsByGroupIdAndUserId(groupId, callerId)) {
            throw new ForbiddenException("Access denied: caller is not a member of this group");
        }

        List<SharedExpense> expenses = sharedExpenseRepository.findByGroupIdOrderByExpenseDateDescCreatedAtDesc(groupId);
        if (expenses.isEmpty()) {
            return Collections.emptyList();
        }

        // Bulk load all splits to avoid N+1 queries
        List<UUID> expenseIds = expenses.stream().map(SharedExpense::getId).toList();
        List<ExpenseSplit> allSplits = expenseSplitRepository.findBySharedExpenseIdIn(expenseIds);
        Map<UUID, List<ExpenseSplit>> splitsByExpenseId = allSplits.stream()
                .collect(Collectors.groupingBy(ExpenseSplit::getSharedExpenseId));

        List<SharedExpenseResponse> responses = new ArrayList<>(expenses.size());
        for (SharedExpense expense : expenses) {
            List<ExpenseSplit> splits = splitsByExpenseId.getOrDefault(expense.getId(), List.of()).stream()
                    .sorted(Comparator.comparing(split -> split.getUserId().toString()))
                    .toList();
            responses.add(GroupMapper.toSharedExpenseResponse(expense, splits));
        }

        return responses;
    }

    @Override
    public GroupBalancesResponse getGroupBalances(UUID groupId, Jwt jwt) {
        if (groupId == null) {
            throw new InvalidRequestException("Group ID is required");
        }

        UUID callerId = extractUserId(jwt);

        GroupPersistenceService.GroupFinancialData financialData = groupPersistenceService.getGroupFinancialData(groupId);

        boolean isMember = financialData.members().stream().anyMatch(m -> m.getUserId().equals(callerId));
        if (!isMember) {
            throw new ForbiddenException("Access denied: caller is not a member of this group");
        }

        List<UUID> memberIds = financialData.members().stream().map(GroupMember::getUserId).toList();

        GroupFinancialSummary financialSummary = netBalanceCalculator.calculateGroupBalances(
                groupId,
                memberIds,
                financialData.expenses(),
                financialData.splits()
        );

        Map<UUID, BigDecimal> netBalancesMap = financialSummary.memberSummaries().stream()
                .collect(Collectors.toMap(MemberFinancialSummary::userId, MemberFinancialSummary::netBalance));

        List<RawSettlement> rawSettlements = greedySettlementCalculator.calculateSettlements(netBalancesMap);

        Map<UUID, String> resolvedNames = new HashMap<>(memberIds.size());
        for (UUID memberId : memberIds) {
            PublicUserResponse user = userServiceClient.getUserById(memberId, jwt);
            resolvedNames.put(memberId, user.fullName());
        }

        List<MemberBalanceResponse> balances = new ArrayList<>(financialSummary.memberSummaries().size());
        for (MemberFinancialSummary summary : financialSummary.memberSummaries()) {
            balances.add(GroupMapper.toMemberBalanceResponse(summary, resolvedNames.get(summary.userId())));
        }

        List<SettlementResponse> settlements = new ArrayList<>(rawSettlements.size());
        for (RawSettlement raw : rawSettlements) {
            settlements.add(GroupMapper.toSettlementResponse(
                    raw,
                    resolvedNames.get(raw.fromUserId()),
                    resolvedNames.get(raw.toUserId())
            ));
        }

        return GroupMapper.toGroupBalancesResponse(groupId, financialSummary.totalExpenses(), balances, settlements);
    }

    @Override
    public List<SettlementResponse> getGroupSettlements(UUID groupId, Jwt jwt) {
        return getGroupBalances(groupId, jwt).settlements();
    }

    private UUID extractUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new InvalidRequestException("Valid authenticated JWT subject is required");
        }
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException ex) {
            throw new InvalidRequestException("JWT subject must be a valid UUID");
        }
    }
}
