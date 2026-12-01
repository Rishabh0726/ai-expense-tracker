package com.expensetracker.splittingservice.service;

import com.expensetracker.splittingservice.dto.ParticipantSplit;
import com.expensetracker.splittingservice.entity.ExpenseGroup;
import com.expensetracker.splittingservice.entity.ExpenseSplit;
import com.expensetracker.splittingservice.entity.GroupMember;
import com.expensetracker.splittingservice.entity.SharedExpense;
import com.expensetracker.splittingservice.exception.DuplicateResourceException;
import com.expensetracker.splittingservice.exception.ResourceNotFoundException;
import com.expensetracker.splittingservice.repository.ExpenseSplitRepository;
import com.expensetracker.splittingservice.repository.GroupMemberRepository;
import com.expensetracker.splittingservice.repository.GroupRepository;
import com.expensetracker.splittingservice.repository.SharedExpenseRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GroupPersistenceService {

    public record PersistedSharedExpense(
            SharedExpense expense,
            List<ExpenseSplit> splits
    ) {
    }

    public record GroupFinancialData(
            ExpenseGroup group,
            List<GroupMember> members,
            List<SharedExpense> expenses,
            List<ExpenseSplit> splits
    ) {
    }

    private final GroupRepository groupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final SharedExpenseRepository sharedExpenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;

    public GroupPersistenceService(
            GroupRepository groupRepository,
            GroupMemberRepository groupMemberRepository,
            SharedExpenseRepository sharedExpenseRepository,
            ExpenseSplitRepository expenseSplitRepository) {
        this.groupRepository = groupRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.sharedExpenseRepository = sharedExpenseRepository;
        this.expenseSplitRepository = expenseSplitRepository;
    }

    @Transactional
    public ExpenseGroup createGroupWithCreator(String name, UUID creatorId, Clock clock) {
        ExpenseGroup group = new ExpenseGroup(name.trim(), creatorId);
        group.setCreatedAt(LocalDateTime.now(clock));
        ExpenseGroup savedGroup = groupRepository.saveAndFlush(group);

        GroupMember creatorMember = new GroupMember(savedGroup.getId(), creatorId);
        creatorMember.setJoinedAt(savedGroup.getCreatedAt());
        groupMemberRepository.saveAndFlush(creatorMember);

        return savedGroup;
    }

    @Transactional
    public GroupMember addMember(UUID groupId, UUID userId, Clock clock) {
        GroupMember member = new GroupMember(groupId, userId);
        member.setJoinedAt(LocalDateTime.now(clock));
        try {
            return groupMemberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException("User is already a member of this group");
        }
    }

    @Transactional
    public PersistedSharedExpense createSharedExpenseWithSplits(
            UUID groupId,
            UUID paidBy,
            String title,
            BigDecimal totalAmount,
            LocalDate expenseDate,
            List<ParticipantSplit> splits,
            Clock clock) {
        SharedExpense expense = new SharedExpense(groupId, paidBy, title.trim(), totalAmount, expenseDate);
        expense.setCreatedAt(LocalDateTime.now(clock));
        SharedExpense savedExpense = sharedExpenseRepository.save(expense);

        List<ExpenseSplit> splitEntities = new ArrayList<>(splits.size());
        for (ParticipantSplit split : splits) {
            ExpenseSplit entity = new ExpenseSplit(savedExpense.getId(), split.userId(), split.amountOwed());
            splitEntities.add(entity);
        }
        List<ExpenseSplit> savedSplits = expenseSplitRepository.saveAll(splitEntities);
        sharedExpenseRepository.flush();
        expenseSplitRepository.flush();

        return new PersistedSharedExpense(savedExpense, savedSplits);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public GroupFinancialData getGroupFinancialData(UUID groupId) {
        ExpenseGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found with id: " + groupId));
        List<GroupMember> members = groupMemberRepository.findByGroupIdOrderByJoinedAtAsc(groupId);
        List<SharedExpense> expenses = sharedExpenseRepository.findByGroupId(groupId);
        List<ExpenseSplit> splits;
        if (expenses.isEmpty()) {
            splits = List.of();
        } else {
            List<UUID> expenseIds = expenses.stream().map(SharedExpense::getId).toList();
            splits = expenseSplitRepository.findBySharedExpenseIdIn(expenseIds);
        }
        return new GroupFinancialData(group, members, expenses, splits);
    }
}
