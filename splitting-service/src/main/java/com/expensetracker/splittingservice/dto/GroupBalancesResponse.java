package com.expensetracker.splittingservice.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record GroupBalancesResponse(
        UUID groupId,
        BigDecimal totalExpenses,
        List<MemberBalanceResponse> balances,
        List<SettlementResponse> settlements
) {
}
