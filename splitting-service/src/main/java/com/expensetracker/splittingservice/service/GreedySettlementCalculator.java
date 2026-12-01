package com.expensetracker.splittingservice.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class GreedySettlementCalculator {

    private static final int SCALE = 2;

    private static class DebtorState {
        private final UUID userId;
        private BigDecimal amountOwed;

        DebtorState(UUID userId, BigDecimal amountOwed) {
            this.userId = userId;
            this.amountOwed = amountOwed;
        }
    }

    private static class CreditorState {
        private final UUID userId;
        private BigDecimal amountReceivable;

        CreditorState(UUID userId, BigDecimal amountReceivable) {
            this.userId = userId;
            this.amountReceivable = amountReceivable;
        }
    }

    public List<RawSettlement> calculateSettlements(Map<UUID, BigDecimal> netBalances) {
        if (netBalances == null || netBalances.isEmpty()) {
            return Collections.emptyList();
        }

        BigDecimal sumOfBalances = netBalances.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (sumOfBalances.setScale(SCALE, RoundingMode.HALF_UP).compareTo(BigDecimal.ZERO) != 0) {
            throw new IllegalArgumentException("Invalid balances: sum of net balances must equal zero");
        }

        List<DebtorState> debtors = new ArrayList<>();
        List<CreditorState> creditors = new ArrayList<>();

        for (Map.Entry<UUID, BigDecimal> entry : netBalances.entrySet()) {
            UUID userId = entry.getKey();
            BigDecimal balance = entry.getValue();
            if (userId == null || balance == null) {
                throw new IllegalArgumentException("User ID and net balance must not be null");
            }
            if (balance.scale() > SCALE && balance.stripTrailingZeros().scale() > SCALE) {
                throw new IllegalArgumentException("Net balance must have at most " + SCALE + " decimal places");
            }

            BigDecimal scaledBalance = balance.setScale(SCALE, RoundingMode.HALF_UP);
            if (scaledBalance.compareTo(BigDecimal.ZERO) < 0) {
                debtors.add(new DebtorState(userId, scaledBalance.negate()));
            } else if (scaledBalance.compareTo(BigDecimal.ZERO) > 0) {
                creditors.add(new CreditorState(userId, scaledBalance));
            }
        }

        if (debtors.isEmpty() && creditors.isEmpty()) {
            return Collections.emptyList();
        }

        List<RawSettlement> settlements = new ArrayList<>();

        while (!debtors.isEmpty() && !creditors.isEmpty()) {
            debtors.sort((d1, d2) -> {
                int cmp = d2.amountOwed.compareTo(d1.amountOwed);
                if (cmp != 0) {
                    return cmp;
                }
                return d1.userId.toString().compareTo(d2.userId.toString());
            });

            creditors.sort((c1, c2) -> {
                int cmp = c2.amountReceivable.compareTo(c1.amountReceivable);
                if (cmp != 0) {
                    return cmp;
                }
                return c1.userId.toString().compareTo(c2.userId.toString());
            });

            DebtorState debtor = debtors.get(0);
            CreditorState creditor = creditors.get(0);

            if (debtor.userId.equals(creditor.userId)) {
                throw new IllegalStateException("Self-transfer detected for user: " + debtor.userId);
            }

            BigDecimal transferAmount = debtor.amountOwed.min(creditor.amountReceivable).setScale(SCALE, RoundingMode.UNNECESSARY);
            if (transferAmount.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalStateException("Transfer amount must be strictly positive");
            }

            settlements.add(new RawSettlement(debtor.userId, creditor.userId, transferAmount));

            debtor.amountOwed = debtor.amountOwed.subtract(transferAmount);
            creditor.amountReceivable = creditor.amountReceivable.subtract(transferAmount);

            if (debtor.amountOwed.compareTo(BigDecimal.ZERO) == 0) {
                debtors.remove(0);
            }
            if (creditor.amountReceivable.compareTo(BigDecimal.ZERO) == 0) {
                creditors.remove(0);
            }
        }

        if (!debtors.isEmpty() || !creditors.isEmpty()) {
            throw new IllegalStateException("Unsettled balances remaining after settlement calculation");
        }

        return settlements;
    }
}
