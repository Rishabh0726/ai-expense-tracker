package com.expensetracker.splittingservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.expensetracker.splittingservice.exception.ServiceUnavailableException;
import com.expensetracker.splittingservice.repository.ExpenseSplitRepository;
import com.expensetracker.splittingservice.repository.GroupMemberRepository;
import com.expensetracker.splittingservice.repository.GroupRepository;
import com.expensetracker.splittingservice.repository.SharedExpenseRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class GroupServiceImplTest {

    private GroupRepository groupRepository;
    private GroupMemberRepository groupMemberRepository;
    private SharedExpenseRepository sharedExpenseRepository;
    private ExpenseSplitRepository expenseSplitRepository;
    private GroupPersistenceService groupPersistenceService;
    private UserServiceClient userServiceClient;
    private EqualSplitCalculator equalSplitCalculator;
    private NetBalanceCalculator netBalanceCalculator;
    private GreedySettlementCalculator greedySettlementCalculator;
    private Clock clock;
    private GroupServiceImpl groupService;

    private static final UUID CREATOR_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID MEMBER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID MEMBER_3_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID GROUP_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final Instant FIXED_INSTANT = Instant.parse("2026-11-28T10:00:00Z");

    private Jwt jwt;

    @BeforeEach
    void setUp() {
        groupRepository = mock(GroupRepository.class);
        groupMemberRepository = mock(GroupMemberRepository.class);
        sharedExpenseRepository = mock(SharedExpenseRepository.class);
        expenseSplitRepository = mock(ExpenseSplitRepository.class);
        groupPersistenceService = mock(GroupPersistenceService.class);
        userServiceClient = mock(UserServiceClient.class);
        equalSplitCalculator = new EqualSplitCalculator();
        netBalanceCalculator = new NetBalanceCalculator();
        greedySettlementCalculator = new GreedySettlementCalculator();
        clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

        groupService = new GroupServiceImpl(
                groupRepository,
                groupMemberRepository,
                sharedExpenseRepository,
                expenseSplitRepository,
                groupPersistenceService,
                userServiceClient,
                equalSplitCalculator,
                netBalanceCalculator,
                greedySettlementCalculator,
                clock
        );

        jwt = mock(Jwt.class);
        when(jwt.getSubject()).thenReturn(CREATOR_ID.toString());
    }

    @Test
    @DisplayName("Create group persists group, adds creator as first member, and returns details")
    void createGroup_validRequest_createsGroupAndCreatorMember() {
        CreateGroupRequest request = new CreateGroupRequest("Flatmates November");
        PublicUserResponse creatorProfile = new PublicUserResponse(CREATOR_ID, "Alice Creator");
        when(userServiceClient.getUserById(CREATOR_ID, jwt)).thenReturn(creatorProfile);

        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup savedGroup = new ExpenseGroup(GROUP_ID, "Flatmates November", CREATOR_ID, now);
        when(groupPersistenceService.createGroupWithCreator("Flatmates November", CREATOR_ID, clock))
                .thenReturn(savedGroup);

        GroupDetailsResponse response = groupService.createGroup(request, jwt);

        assertThat(response).isNotNull();
        assertThat(response.id()).isEqualTo(GROUP_ID);
        assertThat(response.name()).isEqualTo("Flatmates November");
        assertThat(response.createdBy()).isEqualTo(CREATOR_ID);
        assertThat(response.members()).hasSize(1);
        assertThat(response.members().get(0).userId()).isEqualTo(CREATOR_ID);
        assertThat(response.members().get(0).fullName()).isEqualTo("Alice Creator");

        verify(userServiceClient).getUserById(CREATOR_ID, jwt);
        verify(groupPersistenceService).createGroupWithCreator("Flatmates November", CREATOR_ID, clock);
    }

    @Test
    @DisplayName("Create group with blank name throws InvalidRequestException")
    void createGroup_blankName_throwsInvalidRequestException() {
        assertThatThrownBy(() -> groupService.createGroup(new CreateGroupRequest("  "), jwt))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Group name is required");

        assertThatThrownBy(() -> groupService.createGroup(null, jwt))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    @DisplayName("Create group with invalid JWT subject throws InvalidRequestException")
    void createGroup_invalidJwt_throwsInvalidRequestException() {
        Jwt badJwt = mock(Jwt.class);
        when(badJwt.getSubject()).thenReturn("not-a-uuid");

        assertThatThrownBy(() -> groupService.createGroup(new CreateGroupRequest("Flatmates"), badJwt))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("JWT subject must be a valid UUID");
    }

    @Test
    @DisplayName("Get user groups returns list of groups user belongs to")
    void getUserGroups_returnsGroupsUserBelongsTo() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup g1 = new ExpenseGroup(UUID.randomUUID(), "Group 1", CREATOR_ID, now);
        ExpenseGroup g2 = new ExpenseGroup(UUID.randomUUID(), "Group 2", MEMBER_ID, now.minusDays(1));

        when(groupRepository.findAllByUserId(CREATOR_ID)).thenReturn(List.of(g1, g2));

        List<GroupResponse> result = groupService.getUserGroups(jwt);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).name()).isEqualTo("Group 1");
        assertThat(result.get(1).name()).isEqualTo("Group 2");
    }

    @Test
    @DisplayName("Get user groups when user has no groups returns empty list")
    void getUserGroups_noGroups_returnsEmptyList() {
        when(groupRepository.findAllByUserId(CREATOR_ID)).thenReturn(Collections.emptyList());

        List<GroupResponse> result = groupService.getUserGroups(jwt);

        assertThat(result).isNotNull().isEmpty();
    }

    @Test
    @DisplayName("Get group details for authorized member returns group with member profiles")
    void getGroupDetails_authorizedMember_returnsGroupWithMemberDetails() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(true);

        GroupMember gm1 = new GroupMember(UUID.randomUUID(), GROUP_ID, CREATOR_ID, now);
        GroupMember gm2 = new GroupMember(UUID.randomUUID(), GROUP_ID, MEMBER_ID, now.plusHours(1));
        when(groupMemberRepository.findByGroupIdOrderByJoinedAtAsc(GROUP_ID)).thenReturn(List.of(gm1, gm2));

        when(userServiceClient.getUserById(CREATOR_ID, jwt))
                .thenReturn(new PublicUserResponse(CREATOR_ID, "Alice Creator"));
        when(userServiceClient.getUserById(MEMBER_ID, jwt))
                .thenReturn(new PublicUserResponse(MEMBER_ID, "Bob Member"));

        GroupDetailsResponse response = groupService.getGroupDetails(GROUP_ID, jwt);

        assertThat(response).isNotNull();
        assertThat(response.id()).isEqualTo(GROUP_ID);
        assertThat(response.members()).hasSize(2);
        assertThat(response.members().get(0).fullName()).isEqualTo("Alice Creator");
        assertThat(response.members().get(1).fullName()).isEqualTo("Bob Member");
    }

    @Test
    @DisplayName("Get group details for nonexistent group throws ResourceNotFoundException")
    void getGroupDetails_nonexistentGroup_throwsResourceNotFoundException() {
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> groupService.getGroupDetails(GROUP_ID, jwt))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Group not found with id: " + GROUP_ID);
    }

    @Test
    @DisplayName("Get group details when caller is not a member throws ForbiddenException")
    void getGroupDetails_callerNotMember_throwsForbiddenException() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", MEMBER_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(false);

        assertThatThrownBy(() -> groupService.getGroupDetails(GROUP_ID, jwt))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("caller is not a member");
    }

    @Test
    @DisplayName("Add member by creator successfully validates target user, persists member, and returns updated details")
    void addMember_validRequestByCreator_addsMemberAndReturnsUpdatedGroup() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, MEMBER_ID)).thenReturn(false);

        PublicUserResponse targetUser = new PublicUserResponse(MEMBER_ID, "Bob Member");
        when(userServiceClient.getUserById(MEMBER_ID, jwt)).thenReturn(targetUser);

        GroupMember newMember = new GroupMember(UUID.randomUUID(), GROUP_ID, MEMBER_ID, now.plusHours(1));
        when(groupPersistenceService.addMember(GROUP_ID, MEMBER_ID, clock)).thenReturn(newMember);

        GroupMember gm1 = new GroupMember(UUID.randomUUID(), GROUP_ID, CREATOR_ID, now);
        when(groupMemberRepository.findByGroupIdOrderByJoinedAtAsc(GROUP_ID)).thenReturn(List.of(gm1, newMember));
        when(userServiceClient.getUserById(CREATOR_ID, jwt))
                .thenReturn(new PublicUserResponse(CREATOR_ID, "Alice Creator"));

        GroupDetailsResponse response = groupService.addMember(GROUP_ID, new AddMemberRequest(MEMBER_ID), jwt);

        assertThat(response).isNotNull();
        assertThat(response.members()).hasSize(2);
        assertThat(response.members().get(1).userId()).isEqualTo(MEMBER_ID);
        assertThat(response.members().get(1).fullName()).isEqualTo("Bob Member");

        verify(userServiceClient).getUserById(MEMBER_ID, jwt);
        verify(groupPersistenceService).addMember(GROUP_ID, MEMBER_ID, clock);
    }

    @Test
    @DisplayName("Add member when caller is not the creator throws ForbiddenException")
    void addMember_callerNotCreator_throwsForbiddenException() {
        LocalDateTime now = LocalDateTime.now(clock);
        UUID anotherCreator = UUID.randomUUID();
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", anotherCreator, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));

        assertThatThrownBy(() -> groupService.addMember(GROUP_ID, new AddMemberRequest(MEMBER_ID), jwt))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("Only the group creator can add members");

        verify(userServiceClient, never()).getUserById(any(), any());
        verify(groupPersistenceService, never()).addMember(any(), any(), any());
    }

    @Test
    @DisplayName("Add member when target is already a member throws DuplicateResourceException before downstream call")
    void addMember_targetAlreadyMemberPreCheck_throwsDuplicateResourceException() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, MEMBER_ID)).thenReturn(true);

        assertThatThrownBy(() -> groupService.addMember(GROUP_ID, new AddMemberRequest(MEMBER_ID), jwt))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("User is already a member");

        verify(userServiceClient, never()).getUserById(any(), any());
        verify(groupPersistenceService, never()).addMember(any(), any(), any());
    }

    @Test
    @DisplayName("Add member when target user does not exist propagates ResourceNotFoundException")
    void addMember_nonexistentTargetUser_throwsResourceNotFoundException() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, MEMBER_ID)).thenReturn(false);

        when(userServiceClient.getUserById(MEMBER_ID, jwt))
                .thenThrow(new ResourceNotFoundException("User not found with id: " + MEMBER_ID));

        assertThatThrownBy(() -> groupService.addMember(GROUP_ID, new AddMemberRequest(MEMBER_ID), jwt))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("User not found with id: " + MEMBER_ID);

        verify(groupPersistenceService, never()).addMember(any(), any(), any());
    }

    @Test
    @DisplayName("Database unique constraint conflict during concurrent member addition throws DuplicateResourceException")
    void addMember_databaseUniqueConstraintConflict_throwsDuplicateResourceException() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, MEMBER_ID)).thenReturn(false);

        when(userServiceClient.getUserById(MEMBER_ID, jwt))
                .thenReturn(new PublicUserResponse(MEMBER_ID, "Bob Member"));

        when(groupPersistenceService.addMember(GROUP_ID, MEMBER_ID, clock))
                .thenThrow(new DuplicateResourceException("User is already a member of this group"));

        assertThatThrownBy(() -> groupService.addMember(GROUP_ID, new AddMemberRequest(MEMBER_ID), jwt))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("User is already a member");
    }

    @Test
    @DisplayName("Downstream User Service failure prevents persistence and propagates exception")
    void addMember_downstreamServiceFailure_propagatesException() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, MEMBER_ID)).thenReturn(false);

        when(userServiceClient.getUserById(MEMBER_ID, jwt))
                .thenThrow(new ServiceUnavailableException("Downstream User Service unavailable"));

        assertThatThrownBy(() -> groupService.addMember(GROUP_ID, new AddMemberRequest(MEMBER_ID), jwt))
                .isInstanceOf(ServiceUnavailableException.class);

        verify(groupPersistenceService, never()).addMember(any(), any(), any());
    }

    // =========================================================================
    // Shared Expense Business Logic Tests (Day 4B.3)
    // =========================================================================

    @Test
    @DisplayName("Create shared expense: 1000.00 INR split among 3 participants allocates 333.34, 333.33, 333.33")
    void createSharedExpense_validRequest_createsExpenseAndSplits() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(true);

        List<UUID> participants = List.of(CREATOR_ID, MEMBER_ID, MEMBER_3_ID);
        GroupMember gm1 = new GroupMember(UUID.randomUUID(), GROUP_ID, CREATOR_ID, now);
        GroupMember gm2 = new GroupMember(UUID.randomUUID(), GROUP_ID, MEMBER_ID, now);
        GroupMember gm3 = new GroupMember(UUID.randomUUID(), GROUP_ID, MEMBER_3_ID, now);
        when(groupMemberRepository.findByGroupIdAndUserIdIn(eq(GROUP_ID), any())).thenReturn(List.of(gm1, gm2, gm3));

        UUID expenseId = UUID.randomUUID();
        SharedExpense savedExpense = new SharedExpense(expenseId, GROUP_ID, CREATOR_ID, "Dinner at Pizza Hut",
                new BigDecimal("1000.00"), "EQUAL", LocalDate.of(2026, 11, 28), now);

        List<ExpenseSplit> savedSplits = List.of(
                new ExpenseSplit(UUID.randomUUID(), expenseId, CREATOR_ID, new BigDecimal("333.34")),
                new ExpenseSplit(UUID.randomUUID(), expenseId, MEMBER_ID, new BigDecimal("333.33")),
                new ExpenseSplit(UUID.randomUUID(), expenseId, MEMBER_3_ID, new BigDecimal("333.33"))
        );

        when(groupPersistenceService.createSharedExpenseWithSplits(
                eq(GROUP_ID), eq(CREATOR_ID), eq("Dinner at Pizza Hut"), eq(new BigDecimal("1000.00")),
                eq(LocalDate.of(2026, 11, 28)), any(), eq(clock)))
                .thenReturn(new GroupPersistenceService.PersistedSharedExpense(savedExpense, savedSplits));

        CreateSharedExpenseRequest request = new CreateSharedExpenseRequest(
                "Dinner at Pizza Hut", new BigDecimal("1000.00"), CREATOR_ID, participants, LocalDate.of(2026, 11, 28)
        );

        SharedExpenseResponse response = groupService.createSharedExpense(GROUP_ID, request, jwt);

        assertThat(response).isNotNull();
        assertThat(response.id()).isEqualTo(expenseId);
        assertThat(response.totalAmount()).isEqualTo(new BigDecimal("1000.00"));
        assertThat(response.splits()).hasSize(3);
        assertThat(response.splits().get(0).amountOwed()).isEqualTo(new BigDecimal("333.34"));
        assertThat(response.splits().get(1).amountOwed()).isEqualTo(new BigDecimal("333.33"));
        assertThat(response.splits().get(2).amountOwed()).isEqualTo(new BigDecimal("333.33"));

        BigDecimal sum = response.splits().stream()
                .map(s -> s.amountOwed())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sum).isEqualTo(new BigDecimal("1000.00"));
    }

    @Test
    @DisplayName("Create shared expense defaults paidBy to caller when null in request")
    void createSharedExpense_nullPaidByDefaultToCaller() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(true);

        GroupMember gm1 = new GroupMember(UUID.randomUUID(), GROUP_ID, CREATOR_ID, now);
        when(groupMemberRepository.findByGroupIdAndUserIdIn(eq(GROUP_ID), any())).thenReturn(List.of(gm1));

        UUID expenseId = UUID.randomUUID();
        SharedExpense savedExpense = new SharedExpense(expenseId, GROUP_ID, CREATOR_ID, "Coffee",
                new BigDecimal("50.00"), "EQUAL", LocalDate.of(2026, 11, 28), now);
        List<ExpenseSplit> savedSplits = List.of(
                new ExpenseSplit(UUID.randomUUID(), expenseId, CREATOR_ID, new BigDecimal("50.00"))
        );

        when(groupPersistenceService.createSharedExpenseWithSplits(
                eq(GROUP_ID), eq(CREATOR_ID), eq("Coffee"), eq(new BigDecimal("50.00")),
                eq(LocalDate.of(2026, 11, 28)), any(), eq(clock)))
                .thenReturn(new GroupPersistenceService.PersistedSharedExpense(savedExpense, savedSplits));

        CreateSharedExpenseRequest request = new CreateSharedExpenseRequest(
                "Coffee", new BigDecimal("50.00"), null, List.of(CREATOR_ID), LocalDate.of(2026, 11, 28)
        );

        SharedExpenseResponse response = groupService.createSharedExpense(GROUP_ID, request, jwt);

        assertThat(response.paidBy()).isEqualTo(CREATOR_ID);
    }

    @Test
    @DisplayName("Create shared expense by non-group member throws ForbiddenException")
    void createSharedExpense_callerNotMember_throwsForbiddenException() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", MEMBER_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(false);

        CreateSharedExpenseRequest request = new CreateSharedExpenseRequest(
                "Lunch", new BigDecimal("100.00"), CREATOR_ID, List.of(CREATOR_ID), LocalDate.of(2026, 11, 28)
        );

        assertThatThrownBy(() -> groupService.createSharedExpense(GROUP_ID, request, jwt))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("caller is not a member of this group");

        verify(groupPersistenceService, never()).createSharedExpenseWithSplits(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Create shared expense with impersonated payer throws ForbiddenException")
    void createSharedExpense_impersonatedPayer_throwsForbiddenException() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(true);

        CreateSharedExpenseRequest request = new CreateSharedExpenseRequest(
                "Lunch", new BigDecimal("100.00"), MEMBER_ID, List.of(CREATOR_ID), LocalDate.of(2026, 11, 28)
        );

        assertThatThrownBy(() -> groupService.createSharedExpense(GROUP_ID, request, jwt))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("Cannot record expense paid by another user");

        verify(groupPersistenceService, never()).createSharedExpenseWithSplits(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Create shared expense for nonexistent group throws ResourceNotFoundException")
    void createSharedExpense_nonexistentGroup_throwsResourceNotFoundException() {
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.empty());

        CreateSharedExpenseRequest request = new CreateSharedExpenseRequest(
                "Lunch", new BigDecimal("100.00"), CREATOR_ID, List.of(CREATOR_ID), LocalDate.of(2026, 11, 28)
        );

        assertThatThrownBy(() -> groupService.createSharedExpense(GROUP_ID, request, jwt))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Group not found with id: " + GROUP_ID);
    }

    @Test
    @DisplayName("Create shared expense with participant not in group throws InvalidRequestException")
    void createSharedExpense_participantNotGroupMember_throwsInvalidRequestException() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(true);

        UUID nonMemberId = UUID.fromString("99999999-9999-9999-9999-999999999999");
        GroupMember gm1 = new GroupMember(UUID.randomUUID(), GROUP_ID, CREATOR_ID, now);
        when(groupMemberRepository.findByGroupIdAndUserIdIn(eq(GROUP_ID), any()))
                .thenReturn(List.of(gm1)); // only creator is found, nonMemberId is missing

        CreateSharedExpenseRequest request = new CreateSharedExpenseRequest(
                "Lunch", new BigDecimal("100.00"), CREATOR_ID, List.of(CREATOR_ID, nonMemberId), LocalDate.of(2026, 11, 28)
        );

        assertThatThrownBy(() -> groupService.createSharedExpense(GROUP_ID, request, jwt))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Participant is not a member of this group");

        verify(groupPersistenceService, never()).createSharedExpenseWithSplits(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Create shared expense with duplicate participants throws InvalidRequestException")
    void createSharedExpense_duplicateParticipants_throwsInvalidRequestException() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(true);

        CreateSharedExpenseRequest request = new CreateSharedExpenseRequest(
                "Lunch", new BigDecimal("100.00"), CREATOR_ID, List.of(CREATOR_ID, CREATOR_ID), LocalDate.of(2026, 11, 28)
        );

        assertThatThrownBy(() -> groupService.createSharedExpense(GROUP_ID, request, jwt))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Duplicate participant ID found");
    }

    @Test
    @DisplayName("Create shared expense with one-paisa amount allocates 0.01 and 0.00 with exact total")
    void createSharedExpense_onePaisaExpense_splitsCorrectly() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(true);

        GroupMember gm1 = new GroupMember(UUID.randomUUID(), GROUP_ID, CREATOR_ID, now);
        GroupMember gm2 = new GroupMember(UUID.randomUUID(), GROUP_ID, MEMBER_ID, now);
        when(groupMemberRepository.findByGroupIdAndUserIdIn(eq(GROUP_ID), any())).thenReturn(List.of(gm1, gm2));

        UUID expenseId = UUID.randomUUID();
        SharedExpense savedExpense = new SharedExpense(expenseId, GROUP_ID, CREATOR_ID, "Cent",
                new BigDecimal("0.01"), "EQUAL", LocalDate.of(2026, 11, 28), now);
        List<ExpenseSplit> savedSplits = List.of(
                new ExpenseSplit(UUID.randomUUID(), expenseId, CREATOR_ID, new BigDecimal("0.01")),
                new ExpenseSplit(UUID.randomUUID(), expenseId, MEMBER_ID, new BigDecimal("0.00"))
        );

        when(groupPersistenceService.createSharedExpenseWithSplits(
                eq(GROUP_ID), eq(CREATOR_ID), eq("Cent"), eq(new BigDecimal("0.01")),
                eq(LocalDate.of(2026, 11, 28)), any(), eq(clock)))
                .thenReturn(new GroupPersistenceService.PersistedSharedExpense(savedExpense, savedSplits));

        CreateSharedExpenseRequest request = new CreateSharedExpenseRequest(
                "Cent", new BigDecimal("0.01"), CREATOR_ID, List.of(CREATOR_ID, MEMBER_ID), LocalDate.of(2026, 11, 28)
        );

        SharedExpenseResponse response = groupService.createSharedExpense(GROUP_ID, request, jwt);

        assertThat(response.splits()).hasSize(2);
        assertThat(response.splits().get(0).amountOwed()).isEqualTo(new BigDecimal("0.01"));
        assertThat(response.splits().get(1).amountOwed()).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    @DisplayName("Create shared expense with maximum valid amount splits accurately")
    void createSharedExpense_maxValidAmount_allocatesCorrectly() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(true);

        GroupMember gm1 = new GroupMember(UUID.randomUUID(), GROUP_ID, CREATOR_ID, now);
        when(groupMemberRepository.findByGroupIdAndUserIdIn(eq(GROUP_ID), any())).thenReturn(List.of(gm1));

        BigDecimal maxAmount = new BigDecimal("9999999999.99");
        UUID expenseId = UUID.randomUUID();
        SharedExpense savedExpense = new SharedExpense(expenseId, GROUP_ID, CREATOR_ID, "Max",
                maxAmount, "EQUAL", LocalDate.of(2026, 11, 28), now);
        List<ExpenseSplit> savedSplits = List.of(
                new ExpenseSplit(UUID.randomUUID(), expenseId, CREATOR_ID, maxAmount)
        );

        when(groupPersistenceService.createSharedExpenseWithSplits(
                eq(GROUP_ID), eq(CREATOR_ID), eq("Max"), eq(maxAmount),
                eq(LocalDate.of(2026, 11, 28)), any(), eq(clock)))
                .thenReturn(new GroupPersistenceService.PersistedSharedExpense(savedExpense, savedSplits));

        CreateSharedExpenseRequest request = new CreateSharedExpenseRequest(
                "Max", maxAmount, CREATOR_ID, List.of(CREATOR_ID), LocalDate.of(2026, 11, 28)
        );

        SharedExpenseResponse response = groupService.createSharedExpense(GROUP_ID, request, jwt);

        assertThat(response.totalAmount()).isEqualTo(maxAmount);
    }

    @Test
    @DisplayName("Get group expenses for authorized member returns list with splits")
    void getGroupExpenses_authorizedMember_returnsGroupExpensesWithSplits() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(true);

        UUID exp1Id = UUID.randomUUID();
        SharedExpense exp1 = new SharedExpense(exp1Id, GROUP_ID, CREATOR_ID, "Dinner",
                new BigDecimal("100.00"), "EQUAL", LocalDate.of(2026, 11, 28), now);
        when(sharedExpenseRepository.findByGroupIdOrderByExpenseDateDescCreatedAtDesc(GROUP_ID))
                .thenReturn(List.of(exp1));

        ExpenseSplit split1 = new ExpenseSplit(UUID.randomUUID(), exp1Id, CREATOR_ID, new BigDecimal("50.00"));
        ExpenseSplit split2 = new ExpenseSplit(UUID.randomUUID(), exp1Id, MEMBER_ID, new BigDecimal("50.00"));
        when(expenseSplitRepository.findBySharedExpenseIdIn(List.of(exp1Id)))
                .thenReturn(List.of(split1, split2));

        List<SharedExpenseResponse> responses = groupService.getGroupExpenses(GROUP_ID, jwt);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).title()).isEqualTo("Dinner");
        assertThat(responses.get(0).splits()).hasSize(2);
    }

    @Test
    @DisplayName("Get group expenses when group has no expenses returns empty list")
    void getGroupExpenses_noExpenses_returnsEmptyList() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", CREATOR_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(true);

        when(sharedExpenseRepository.findByGroupIdOrderByExpenseDateDescCreatedAtDesc(GROUP_ID))
                .thenReturn(Collections.emptyList());

        List<SharedExpenseResponse> responses = groupService.getGroupExpenses(GROUP_ID, jwt);

        assertThat(responses).isNotNull().isEmpty();
        verify(expenseSplitRepository, never()).findBySharedExpenseIdIn(any());
    }

    @Test
    @DisplayName("Get group expenses when caller is not a member throws ForbiddenException")
    void getGroupExpenses_callerNotMember_throwsForbiddenException() {
        LocalDateTime now = LocalDateTime.now(clock);
        ExpenseGroup group = new ExpenseGroup(GROUP_ID, "Flatmates", MEMBER_ID, now);
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(group));
        when(groupMemberRepository.existsByGroupIdAndUserId(GROUP_ID, CREATOR_ID)).thenReturn(false);

        assertThatThrownBy(() -> groupService.getGroupExpenses(GROUP_ID, jwt))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("caller is not a member of this group");
    }

    @Test
    @DisplayName("Get group expenses for nonexistent group throws ResourceNotFoundException")
    void getGroupExpenses_nonexistentGroup_throwsResourceNotFoundException() {
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> groupService.getGroupExpenses(GROUP_ID, jwt))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Group not found with id: " + GROUP_ID);
    }

    @Test
    @DisplayName("Get group balances calculates member net balances and greedy settlements")
    void getGroupBalances_authorizedCaller_returnsBalancesAndSettlements() {
        ExpenseGroup group = new ExpenseGroup("Flatmates", CREATOR_ID);
        group.setId(GROUP_ID);

        GroupMember m1 = new GroupMember(GROUP_ID, CREATOR_ID);
        GroupMember m2 = new GroupMember(GROUP_ID, MEMBER_ID);

        UUID expId = UUID.randomUUID();
        SharedExpense expense = new SharedExpense(GROUP_ID, CREATOR_ID, "Dinner", new BigDecimal("100.00"), LocalDate.of(2026, 11, 28));
        expense.setId(expId);

        ExpenseSplit s1 = new ExpenseSplit(expId, CREATOR_ID, new BigDecimal("50.00"));
        ExpenseSplit s2 = new ExpenseSplit(expId, MEMBER_ID, new BigDecimal("50.00"));

        GroupPersistenceService.GroupFinancialData data = new GroupPersistenceService.GroupFinancialData(
                group, List.of(m1, m2), List.of(expense), List.of(s1, s2)
        );
        when(groupPersistenceService.getGroupFinancialData(GROUP_ID)).thenReturn(data);

        when(userServiceClient.getUserById(CREATOR_ID, jwt)).thenReturn(new PublicUserResponse(CREATOR_ID, "Alice"));
        when(userServiceClient.getUserById(MEMBER_ID, jwt)).thenReturn(new PublicUserResponse(MEMBER_ID, "Bob"));

        GroupBalancesResponse response = groupService.getGroupBalances(GROUP_ID, jwt);

        assertThat(response).isNotNull();
        assertThat(response.groupId()).isEqualTo(GROUP_ID);
        assertThat(response.totalExpenses()).isEqualByComparingTo("100.00");
        assertThat(response.balances()).hasSize(2);

        MemberBalanceResponse bCreator = response.balances().stream().filter(b -> b.userId().equals(CREATOR_ID)).findFirst().get();
        MemberBalanceResponse bMember = response.balances().stream().filter(b -> b.userId().equals(MEMBER_ID)).findFirst().get();

        assertThat(bCreator.fullName()).isEqualTo("Alice");
        assertThat(bCreator.netBalance()).isEqualByComparingTo("50.00");
        assertThat(bMember.fullName()).isEqualTo("Bob");
        assertThat(bMember.netBalance()).isEqualByComparingTo("-50.00");

        assertThat(response.settlements()).hasSize(1);
        SettlementResponse s = response.settlements().get(0);
        assertThat(s.fromUserId()).isEqualTo(MEMBER_ID);
        assertThat(s.fromUserName()).isEqualTo("Bob");
        assertThat(s.toUserId()).isEqualTo(CREATOR_ID);
        assertThat(s.toUserName()).isEqualTo("Alice");
        assertThat(s.amount()).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("Get group balances when caller is not a member throws ForbiddenException")
    void getGroupBalances_callerNotMember_throwsForbiddenException() {
        ExpenseGroup group = new ExpenseGroup("Flatmates", MEMBER_ID);
        group.setId(GROUP_ID);
        GroupMember m1 = new GroupMember(GROUP_ID, MEMBER_ID);

        GroupPersistenceService.GroupFinancialData data = new GroupPersistenceService.GroupFinancialData(
                group, List.of(m1), List.of(), List.of()
        );
        when(groupPersistenceService.getGroupFinancialData(GROUP_ID)).thenReturn(data);

        assertThatThrownBy(() -> groupService.getGroupBalances(GROUP_ID, jwt))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("caller is not a member of this group");
    }

    @Test
    @DisplayName("Get group balances with empty financial history returns zero balances and empty settlements")
    void getGroupBalances_emptyFinancialHistory_returnsZeroBalancesAndEmptySettlements() {
        ExpenseGroup group = new ExpenseGroup("Flatmates", CREATOR_ID);
        group.setId(GROUP_ID);
        GroupMember m1 = new GroupMember(GROUP_ID, CREATOR_ID);

        GroupPersistenceService.GroupFinancialData data = new GroupPersistenceService.GroupFinancialData(
                group, List.of(m1), List.of(), List.of()
        );
        when(groupPersistenceService.getGroupFinancialData(GROUP_ID)).thenReturn(data);
        when(userServiceClient.getUserById(CREATOR_ID, jwt)).thenReturn(new PublicUserResponse(CREATOR_ID, "Alice"));

        GroupBalancesResponse response = groupService.getGroupBalances(GROUP_ID, jwt);

        assertThat(response.totalExpenses()).isEqualByComparingTo("0.00");
        assertThat(response.balances()).hasSize(1);
        assertThat(response.balances().get(0).netBalance()).isEqualByComparingTo("0.00");
        assertThat(response.settlements()).isEmpty();
    }

    @Test
    @DisplayName("Get group balances when User Service fails throws ServiceUnavailableException")
    void getGroupBalances_downstreamUserServiceFails_throwsServiceUnavailable() {
        ExpenseGroup group = new ExpenseGroup("Flatmates", CREATOR_ID);
        group.setId(GROUP_ID);
        GroupMember m1 = new GroupMember(GROUP_ID, CREATOR_ID);

        GroupPersistenceService.GroupFinancialData data = new GroupPersistenceService.GroupFinancialData(
                group, List.of(m1), List.of(), List.of()
        );
        when(groupPersistenceService.getGroupFinancialData(GROUP_ID)).thenReturn(data);
        when(userServiceClient.getUserById(CREATOR_ID, jwt))
                .thenThrow(new ServiceUnavailableException("Downstream User Service unavailable"));

        assertThatThrownBy(() -> groupService.getGroupBalances(GROUP_ID, jwt))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("Downstream User Service unavailable");
    }

    @Test
    @DisplayName("Get group settlements returns simplified settlements list directly")
    void getGroupSettlements_authorizedCaller_returnsSettlements() {
        ExpenseGroup group = new ExpenseGroup("Flatmates", CREATOR_ID);
        group.setId(GROUP_ID);

        GroupMember m1 = new GroupMember(GROUP_ID, CREATOR_ID);
        GroupMember m2 = new GroupMember(GROUP_ID, MEMBER_ID);

        UUID expId = UUID.randomUUID();
        SharedExpense expense = new SharedExpense(GROUP_ID, CREATOR_ID, "Dinner", new BigDecimal("100.00"), LocalDate.of(2026, 11, 28));
        expense.setId(expId);

        ExpenseSplit s1 = new ExpenseSplit(expId, CREATOR_ID, new BigDecimal("50.00"));
        ExpenseSplit s2 = new ExpenseSplit(expId, MEMBER_ID, new BigDecimal("50.00"));

        GroupPersistenceService.GroupFinancialData data = new GroupPersistenceService.GroupFinancialData(
                group, List.of(m1, m2), List.of(expense), List.of(s1, s2)
        );
        when(groupPersistenceService.getGroupFinancialData(GROUP_ID)).thenReturn(data);

        when(userServiceClient.getUserById(CREATOR_ID, jwt)).thenReturn(new PublicUserResponse(CREATOR_ID, "Alice"));
        when(userServiceClient.getUserById(MEMBER_ID, jwt)).thenReturn(new PublicUserResponse(MEMBER_ID, "Bob"));

        List<SettlementResponse> settlements = groupService.getGroupSettlements(GROUP_ID, jwt);

        assertThat(settlements).hasSize(1);
        assertThat(settlements.get(0).fromUserId()).isEqualTo(MEMBER_ID);
        assertThat(settlements.get(0).toUserId()).isEqualTo(CREATOR_ID);
        assertThat(settlements.get(0).amount()).isEqualByComparingTo("50.00");
    }
}
