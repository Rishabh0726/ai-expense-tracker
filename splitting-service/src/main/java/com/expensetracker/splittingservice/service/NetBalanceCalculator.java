package com.expensetracker.splittingservice.service;

import com.expensetracker.splittingservice.entity.ExpenseSplit;
import com.expensetracker.splittingservice.entity.SharedExpense;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class NetBalanceCalculator {

    private static final int SCALE = 2;

    public GroupFinancialSummary calculateGroupBalances(
            UUID groupId,
            Collection<UUID> memberIds,
            List<SharedExpense> expenses,
            List<ExpenseSplit> splits) {

        if (groupId == null) {
            throw new IllegalArgumentException("Group ID must not be null");
        }
        if (memberIds == null || memberIds.isEmpty()) {
            throw new IllegalArgumentException("Group member IDs must not be null or empty");
        }

        Set<UUID> memberSet = new HashSet<>();
        for (UUID memberId : memberIds) {
            if (memberId == null) {
                throw new IllegalArgumentException("Member ID must not be null");
            }
            if (!memberSet.add(memberId)) {
                throw new IllegalArgumentException("Duplicate member ID in group: " + memberId);
            }
        }

        List<SharedExpense> safeExpenses = expenses != null ? expenses : Collections.emptyList();
        List<ExpenseSplit> safeSplits = splits != null ? splits : Collections.emptyList();

        Set<UUID> expenseIds = new HashSet<>(safeExpenses.size());
        for (SharedExpense expense : safeExpenses) {
            if (expense.getId() == null) {
                throw new IllegalStateException("Financial integrity validation failed: expense has null ID");
            }
            if (!groupId.equals(expense.getGroupId())) {
                throw new IllegalStateException("Financial integrity validation failed: expense does not belong to group");
            }
            if (!memberSet.contains(expense.getPaidBy())) {
                throw new IllegalStateException("Financial integrity validation failed: expense payer is not a group member");
            }
            if (expense.getTotalAmount() == null || expense.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalStateException("Financial integrity validation failed: expense amount must be positive");
            }
            if (!expenseIds.add(expense.getId())) {
                throw new IllegalStateException("Financial integrity validation failed: duplicate expense ID in list");
            }
        }

        Map<UUID, List<ExpenseSplit>> splitsByExpense = safeSplits.stream()
                .collect(Collectors.groupingBy(ExpenseSplit::getSharedExpenseId));

        for (ExpenseSplit split : safeSplits) {
            if (split.getSharedExpenseId() == null || !expenseIds.contains(split.getSharedExpenseId())) {
                throw new IllegalStateException("Financial integrity validation failed: split does not belong to a group expense");
            }
            if (split.getUserId() == null || !memberSet.contains(split.getUserId())) {
                throw new IllegalStateException("Financial integrity validation failed: split participant is not a group member");
            }
            if (split.getAmountOwed() == null || split.getAmountOwed().compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalStateException("Financial integrity validation failed: split amount cannot be negative");
            }
        }

        for (SharedExpense expense : safeExpenses) {
            List<ExpenseSplit> expSplits = splitsByExpense.getOrDefault(expense.getId(), Collections.emptyList());
            if (expSplits.isEmpty()) {
                throw new IllegalStateException("Financial integrity validation failed: expense has no recorded splits");
            }

            BigDecimal totalShares = expSplits.stream()
                    .map(ExpenseSplit::getAmountOwed)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            if (totalShares.setScale(SCALE, RoundingMode.UNNECESSARY)
                    .compareTo(expense.getTotalAmount().setScale(SCALE, RoundingMode.UNNECESSARY)) != 0) {
                throw new IllegalStateException(
                        "Financial integrity validation failed: sum of shares does not equal expense total for expense " + expense.getId());
            }
        }

        Map<UUID, BigDecimal> totalPaidMap = new HashMap<>(memberSet.size());
        Map<UUID, BigDecimal> totalOwedMap = new HashMap<>(memberSet.size());

        for (UUID memberId : memberSet) {
            totalPaidMap.put(memberId, BigDecimal.ZERO.setScale(SCALE, RoundingMode.UNNECESSARY));
            totalOwedMap.put(memberId, BigDecimal.ZERO.setScale(SCALE, RoundingMode.UNNECESSARY));
        }

        BigDecimal totalExpenses = BigDecimal.ZERO.setScale(SCALE, RoundingMode.UNNECESSARY);
        for (SharedExpense expense : safeExpenses) {
            BigDecimal amount = expense.getTotalAmount().setScale(SCALE, RoundingMode.UNNECESSARY);
            totalExpenses = totalExpenses.add(amount);
            totalPaidMap.compute(expense.getPaidBy(), (k, v) -> v.add(amount));
        }

        for (ExpenseSplit split : safeSplits) {
            BigDecimal share = split.getAmountOwed().setScale(SCALE, RoundingMode.UNNECESSARY);
            totalOwedMap.compute(split.getUserId(), (k, v) -> v.add(share));
        }

        BigDecimal grandTotalPaid = totalPaidMap.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal grandTotalOwed = totalOwedMap.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);

        if (grandTotalPaid.compareTo(grandTotalOwed) != 0) {
            throw new IllegalStateException("Financial integrity validation failed: group-wide total paid does not equal total owed");
        }

        List<MemberFinancialSummary> summaries = new ArrayList<>(memberSet.size());
        BigDecimal totalNetBalances = BigDecimal.ZERO.setScale(SCALE, RoundingMode.UNNECESSARY);

        for (UUID memberId : memberSet) {
            BigDecimal paid = totalPaidMap.get(memberId).setScale(SCALE, RoundingMode.UNNECESSARY);
            BigDecimal owed = totalOwedMap.get(memberId).setScale(SCALE, RoundingMode.UNNECESSARY);
            BigDecimal net = paid.subtract(owed).setScale(SCALE, RoundingMode.UNNECESSARY);
            totalNetBalances = totalNetBalances.add(net);
            summaries.add(new MemberFinancialSummary(memberId, paid, owed, net));
        }

        if (totalNetBalances.compareTo(BigDecimal.ZERO) != 0) {
            throw new IllegalStateException("Financial integrity validation failed: sum of net balances does not equal zero");
        }

        summaries.sort(Comparator.comparing(summary -> summary.userId().toString()));

        return new GroupFinancialSummary(totalExpenses, summaries);
    }
}
