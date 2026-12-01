package com.expensetracker.splittingservice.mapper;

import com.expensetracker.splittingservice.dto.ExpenseSplitResponse;
import com.expensetracker.splittingservice.dto.GroupBalancesResponse;
import com.expensetracker.splittingservice.dto.GroupDetailsResponse;
import com.expensetracker.splittingservice.dto.GroupMemberResponse;
import com.expensetracker.splittingservice.dto.GroupResponse;
import com.expensetracker.splittingservice.dto.MemberBalanceResponse;
import com.expensetracker.splittingservice.dto.SettlementResponse;
import com.expensetracker.splittingservice.dto.SharedExpenseResponse;
import com.expensetracker.splittingservice.entity.ExpenseGroup;
import com.expensetracker.splittingservice.entity.ExpenseSplit;
import com.expensetracker.splittingservice.entity.GroupMember;
import com.expensetracker.splittingservice.entity.SharedExpense;
import com.expensetracker.splittingservice.service.MemberFinancialSummary;
import com.expensetracker.splittingservice.service.RawSettlement;
import java.math.BigDecimal;
import java.util.List;

public final class GroupMapper {

    private GroupMapper() {
    }

    public static GroupResponse toGroupResponse(ExpenseGroup group) {
        if (group == null) {
            return null;
        }
        return new GroupResponse(
                group.getId(),
                group.getName(),
                group.getCreatedBy(),
                group.getCreatedAt()
        );
    }

    public static GroupDetailsResponse toGroupDetailsResponse(ExpenseGroup group, List<GroupMemberResponse> members) {
        if (group == null) {
            return null;
        }
        return new GroupDetailsResponse(
                group.getId(),
                group.getName(),
                group.getCreatedBy(),
                group.getCreatedAt(),
                members != null ? members : List.of()
        );
    }

    public static GroupMemberResponse toGroupMemberResponse(GroupMember member, String fullName) {
        if (member == null) {
            return null;
        }
        return new GroupMemberResponse(
                member.getUserId(),
                fullName,
                member.getJoinedAt()
        );
    }

    public static ExpenseSplitResponse toExpenseSplitResponse(ExpenseSplit split) {
        if (split == null) {
            return null;
        }
        return new ExpenseSplitResponse(
                split.getId(),
                split.getUserId(),
                split.getAmountOwed()
        );
    }

    public static SharedExpenseResponse toSharedExpenseResponse(SharedExpense expense, List<ExpenseSplit> splits) {
        if (expense == null) {
            return null;
        }
        List<ExpenseSplitResponse> splitResponses = splits != null
                ? splits.stream().map(GroupMapper::toExpenseSplitResponse).toList()
                : List.of();
        return new SharedExpenseResponse(
                expense.getId(),
                expense.getGroupId(),
                expense.getPaidBy(),
                expense.getTitle(),
                expense.getTotalAmount(),
                expense.getSplitType(),
                expense.getExpenseDate(),
                expense.getCreatedAt(),
                splitResponses
        );
    }

    public static MemberBalanceResponse toMemberBalanceResponse(MemberFinancialSummary summary, String fullName) {
        if (summary == null) {
            return null;
        }
        return new MemberBalanceResponse(
                summary.userId(),
                fullName,
                summary.totalPaid(),
                summary.totalOwed(),
                summary.netBalance()
        );
    }

    public static SettlementResponse toSettlementResponse(RawSettlement settlement, String fromUserName, String toUserName) {
        if (settlement == null) {
            return null;
        }
        return new SettlementResponse(
                settlement.fromUserId(),
                fromUserName,
                settlement.toUserId(),
                toUserName,
                settlement.amount()
        );
    }

    public static GroupBalancesResponse toGroupBalancesResponse(
            java.util.UUID groupId,
            BigDecimal totalExpenses,
            List<MemberBalanceResponse> balances,
            List<SettlementResponse> settlements) {
        return new GroupBalancesResponse(
                groupId,
                totalExpenses,
                balances != null ? balances : List.of(),
                settlements != null ? settlements : List.of()
        );
    }
}
