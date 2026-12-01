package com.expensetracker.splittingservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expensetracker.splittingservice.dto.ParticipantSplit;
import com.expensetracker.splittingservice.entity.ExpenseGroup;
import com.expensetracker.splittingservice.entity.ExpenseSplit;
import com.expensetracker.splittingservice.entity.GroupMember;
import com.expensetracker.splittingservice.entity.SharedExpense;
import com.expensetracker.splittingservice.exception.DuplicateResourceException;
import com.expensetracker.splittingservice.repository.ExpenseSplitRepository;
import com.expensetracker.splittingservice.repository.GroupMemberRepository;
import com.expensetracker.splittingservice.repository.GroupRepository;
import com.expensetracker.splittingservice.repository.SharedExpenseRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class GroupPersistenceServiceTest {

    private GroupRepository groupRepository;
    private GroupMemberRepository groupMemberRepository;
    private SharedExpenseRepository sharedExpenseRepository;
    private ExpenseSplitRepository expenseSplitRepository;
    private Clock clock;
    private GroupPersistenceService persistenceService;

    private static final UUID CREATOR_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID MEMBER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID GROUP_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final Instant FIXED_INSTANT = Instant.parse("2026-11-28T10:00:00Z");

    @BeforeEach
    void setUp() {
        groupRepository = mock(GroupRepository.class);
        groupMemberRepository = mock(GroupMemberRepository.class);
        sharedExpenseRepository = mock(SharedExpenseRepository.class);
        expenseSplitRepository = mock(ExpenseSplitRepository.class);
        clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

        persistenceService = new GroupPersistenceService(
                groupRepository,
                groupMemberRepository,
                sharedExpenseRepository,
                expenseSplitRepository
        );
    }

    @Test
    @DisplayName("createGroupWithCreator saves group and creator member atomically")
    void createGroupWithCreator_persistsGroupAndMember() {
        when(groupRepository.saveAndFlush(any(ExpenseGroup.class))).thenAnswer(inv -> {
            ExpenseGroup g = inv.getArgument(0);
            g.setId(GROUP_ID);
            return g;
        });

        ExpenseGroup result = persistenceService.createGroupWithCreator("Flatmates", CREATOR_ID, clock);

        assertThat(result).isNotNull();
        assertThat(result.getId()).isEqualTo(GROUP_ID);
        assertThat(result.getName()).isEqualTo("Flatmates");
        assertThat(result.getCreatedBy()).isEqualTo(CREATOR_ID);

        verify(groupRepository).saveAndFlush(any(ExpenseGroup.class));
        verify(groupMemberRepository).saveAndFlush(any(GroupMember.class));
    }

    @Test
    @DisplayName("addMember saves member with joined timestamp")
    void addMember_persistsMember() {
        when(groupMemberRepository.saveAndFlush(any(GroupMember.class))).thenAnswer(inv -> inv.getArgument(0));

        GroupMember member = persistenceService.addMember(GROUP_ID, MEMBER_ID, clock);

        assertThat(member).isNotNull();
        assertThat(member.getGroupId()).isEqualTo(GROUP_ID);
        assertThat(member.getUserId()).isEqualTo(MEMBER_ID);
        verify(groupMemberRepository).saveAndFlush(any(GroupMember.class));
    }

    @Test
    @DisplayName("addMember translates DataIntegrityViolationException into DuplicateResourceException")
    void addMember_duplicateConstraintViolation_throwsDuplicateResourceException() {
        when(groupMemberRepository.saveAndFlush(any(GroupMember.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry for key uk_group_members_group_user"));

        assertThatThrownBy(() -> persistenceService.addMember(GROUP_ID, MEMBER_ID, clock))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already a member");
    }

    @Test
    @DisplayName("createSharedExpenseWithSplits saves parent expense and all splits within one boundary")
    void createSharedExpenseWithSplits_persistsExpenseAndSplits() {
        UUID expenseId = UUID.randomUUID();
        when(sharedExpenseRepository.save(any(SharedExpense.class))).thenAnswer(inv -> {
            SharedExpense e = inv.getArgument(0);
            e.setId(expenseId);
            return e;
        });

        List<ParticipantSplit> splits = List.of(
                new ParticipantSplit(CREATOR_ID, new BigDecimal("50.00")),
                new ParticipantSplit(MEMBER_ID, new BigDecimal("50.00"))
        );

        when(expenseSplitRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

        GroupPersistenceService.PersistedSharedExpense result = persistenceService.createSharedExpenseWithSplits(
                GROUP_ID, CREATOR_ID, "Groceries", new BigDecimal("100.00"),
                LocalDate.of(2026, 11, 28), splits, clock
        );

        assertThat(result).isNotNull();
        assertThat(result.expense().getId()).isEqualTo(expenseId);
        assertThat(result.splits()).hasSize(2);

        verify(sharedExpenseRepository).save(any(SharedExpense.class));
        verify(expenseSplitRepository).saveAll(any());
        verify(sharedExpenseRepository).flush();
        verify(expenseSplitRepository).flush();
    }

    @Test
    @DisplayName("getGroupFinancialData returns group, members, expenses and splits within read snapshot")
    void getGroupFinancialData_validGroup_returnsFinancialData() {
        ExpenseGroup group = new ExpenseGroup("Flatmates", CREATOR_ID);
        group.setId(GROUP_ID);

        GroupMember m1 = new GroupMember(GROUP_ID, CREATOR_ID);
        GroupMember m2 = new GroupMember(GROUP_ID, MEMBER_ID);

        UUID expId = UUID.randomUUID();
        SharedExpense expense = new SharedExpense(GROUP_ID, CREATOR_ID, "Groceries", new BigDecimal("100.00"), LocalDate.of(2026, 11, 28));
        expense.setId(expId);

        ExpenseSplit split1 = new ExpenseSplit(expId, CREATOR_ID, new BigDecimal("50.00"));
        ExpenseSplit split2 = new ExpenseSplit(expId, MEMBER_ID, new BigDecimal("50.00"));

        when(groupRepository.findById(GROUP_ID)).thenReturn(java.util.Optional.of(group));
        when(groupMemberRepository.findByGroupIdOrderByJoinedAtAsc(GROUP_ID)).thenReturn(List.of(m1, m2));
        when(sharedExpenseRepository.findByGroupId(GROUP_ID)).thenReturn(List.of(expense));
        when(expenseSplitRepository.findBySharedExpenseIdIn(List.of(expId))).thenReturn(List.of(split1, split2));

        GroupPersistenceService.GroupFinancialData data = persistenceService.getGroupFinancialData(GROUP_ID);

        assertThat(data).isNotNull();
        assertThat(data.group().getId()).isEqualTo(GROUP_ID);
        assertThat(data.members()).hasSize(2);
        assertThat(data.expenses()).hasSize(1);
        assertThat(data.splits()).hasSize(2);
    }

    @Test
    @DisplayName("getGroupFinancialData for nonexistent group throws ResourceNotFoundException")
    void getGroupFinancialData_nonexistentGroup_throwsNotFound() {
        when(groupRepository.findById(GROUP_ID)).thenReturn(java.util.Optional.empty());

        assertThatThrownBy(() -> persistenceService.getGroupFinancialData(GROUP_ID))
                .isInstanceOf(com.expensetracker.splittingservice.exception.ResourceNotFoundException.class)
                .hasMessageContaining("Group not found with id: " + GROUP_ID);
    }
}
