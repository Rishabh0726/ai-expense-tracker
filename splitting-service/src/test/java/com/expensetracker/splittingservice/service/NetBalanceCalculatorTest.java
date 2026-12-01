package com.expensetracker.splittingservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expensetracker.splittingservice.entity.ExpenseSplit;
import com.expensetracker.splittingservice.entity.SharedExpense;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NetBalanceCalculatorTest {

    private NetBalanceCalculator calculator;

    private static final UUID GROUP_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID USER_A = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID USER_B = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final UUID USER_C = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
    private static final UUID USER_D = UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd");

    @BeforeEach
    void setUp() {
        calculator = new NetBalanceCalculator();
    }

    private SharedExpense createExpense(UUID expenseId, UUID payer, BigDecimal amount) {
        SharedExpense expense = new SharedExpense(GROUP_ID, payer, "Expense", amount, LocalDate.now());
        expense.setId(expenseId);
        return expense;
    }

    private ExpenseSplit createSplit(UUID expenseId, UUID userId, BigDecimal share) {
        ExpenseSplit split = new ExpenseSplit(expenseId, userId, share);
        split.setId(UUID.randomUUID());
        return split;
    }

    @Test
    @DisplayName("Empty expense history returns zero balances for all members")
    void calculateGroupBalances_emptyExpenseHistory_returnsZeroBalances() {
        GroupFinancialSummary summary = calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A, USER_B),
                Collections.emptyList(),
                Collections.emptyList()
        );

        assertThat(summary.totalExpenses()).isEqualByComparingTo("0.00");
        assertThat(summary.memberSummaries()).hasSize(2);
        for (MemberFinancialSummary m : summary.memberSummaries()) {
            assertThat(m.totalPaid()).isEqualByComparingTo("0.00");
            assertThat(m.totalOwed()).isEqualByComparingTo("0.00");
            assertThat(m.netBalance()).isEqualByComparingTo("0.00");
        }
    }

    @Test
    @DisplayName("Single-member group returns zero net balance")
    void calculateGroupBalances_singleMemberGroup_returnsZeroNetBalance() {
        UUID expId = UUID.randomUUID();
        SharedExpense exp = createExpense(expId, USER_A, new BigDecimal("100.00"));
        ExpenseSplit split = createSplit(expId, USER_A, new BigDecimal("100.00"));

        GroupFinancialSummary summary = calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A),
                List.of(exp),
                List.of(split)
        );

        assertThat(summary.totalExpenses()).isEqualByComparingTo("100.00");
        assertThat(summary.memberSummaries()).hasSize(1);
        MemberFinancialSummary m = summary.memberSummaries().get(0);
        assertThat(m.totalPaid()).isEqualByComparingTo("100.00");
        assertThat(m.totalOwed()).isEqualByComparingTo("100.00");
        assertThat(m.netBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Members with no financial activity are included with zero balances")
    void calculateGroupBalances_membersWithNoFinancialActivity_includesThemWithZeroBalances() {
        UUID expId = UUID.randomUUID();
        SharedExpense exp = createExpense(expId, USER_A, new BigDecimal("100.00"));
        ExpenseSplit s1 = createSplit(expId, USER_A, new BigDecimal("50.00"));
        ExpenseSplit s2 = createSplit(expId, USER_B, new BigDecimal("50.00"));

        GroupFinancialSummary summary = calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A, USER_B, USER_C),
                List.of(exp),
                List.of(s1, s2)
        );

        assertThat(summary.memberSummaries()).hasSize(3);
        MemberFinancialSummary c = summary.memberSummaries().stream()
                .filter(m -> m.userId().equals(USER_C))
                .findFirst().orElseThrow();
        assertThat(c.totalPaid()).isEqualByComparingTo("0.00");
        assertThat(c.totalOwed()).isEqualByComparingTo("0.00");
        assertThat(c.netBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("One expense paid by one member and split among multiple members")
    void calculateGroupBalances_oneExpensePaidByOneSplitAmongMultiple_returnsCorrectBalances() {
        UUID expId = UUID.randomUUID();
        SharedExpense exp = createExpense(expId, USER_A, new BigDecimal("300.00"));
        ExpenseSplit s1 = createSplit(expId, USER_A, new BigDecimal("100.00"));
        ExpenseSplit s2 = createSplit(expId, USER_B, new BigDecimal("100.00"));
        ExpenseSplit s3 = createSplit(expId, USER_C, new BigDecimal("100.00"));

        GroupFinancialSummary summary = calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A, USER_B, USER_C),
                List.of(exp),
                List.of(s1, s2, s3)
        );

        MemberFinancialSummary a = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_A)).findFirst().get();
        MemberFinancialSummary b = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_B)).findFirst().get();
        MemberFinancialSummary c = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_C)).findFirst().get();

        assertThat(a.totalPaid()).isEqualByComparingTo("300.00");
        assertThat(a.totalOwed()).isEqualByComparingTo("100.00");
        assertThat(a.netBalance()).isEqualByComparingTo("200.00");

        assertThat(b.totalPaid()).isEqualByComparingTo("0.00");
        assertThat(b.totalOwed()).isEqualByComparingTo("100.00");
        assertThat(b.netBalance()).isEqualByComparingTo("-100.00");

        assertThat(c.totalPaid()).isEqualByComparingTo("0.00");
        assertThat(c.totalOwed()).isEqualByComparingTo("100.00");
        assertThat(c.netBalance()).isEqualByComparingTo("-100.00");
    }

    @Test
    @DisplayName("Multiple expenses paid by different members calculate cumulative balances correctly")
    void calculateGroupBalances_multipleExpensesPaidByDifferentMembers_returnsCorrectBalances() {
        UUID exp1 = UUID.randomUUID();
        SharedExpense e1 = createExpense(exp1, USER_A, new BigDecimal("120.00"));
        ExpenseSplit s1 = createSplit(exp1, USER_A, new BigDecimal("60.00"));
        ExpenseSplit s2 = createSplit(exp1, USER_B, new BigDecimal("60.00"));

        UUID exp2 = UUID.randomUUID();
        SharedExpense e2 = createExpense(exp2, USER_B, new BigDecimal("60.00"));
        ExpenseSplit s3 = createSplit(exp2, USER_A, new BigDecimal("30.00"));
        ExpenseSplit s4 = createSplit(exp2, USER_B, new BigDecimal("30.00"));

        GroupFinancialSummary summary = calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A, USER_B),
                List.of(e1, e2),
                List.of(s1, s2, s3, s4)
        );

        MemberFinancialSummary a = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_A)).findFirst().get();
        MemberFinancialSummary b = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_B)).findFirst().get();

        assertThat(a.totalPaid()).isEqualByComparingTo("120.00");
        assertThat(a.totalOwed()).isEqualByComparingTo("90.00");
        assertThat(a.netBalance()).isEqualByComparingTo("30.00");

        assertThat(b.totalPaid()).isEqualByComparingTo("60.00");
        assertThat(b.totalOwed()).isEqualByComparingTo("90.00");
        assertThat(b.netBalance()).isEqualByComparingTo("-30.00");
    }

    @Test
    @DisplayName("Different participant subsets across expenses are calculated accurately")
    void calculateGroupBalances_differentParticipantSubsets_returnsCorrectBalances() {
        UUID exp1 = UUID.randomUUID();
        SharedExpense e1 = createExpense(exp1, USER_A, new BigDecimal("100.00"));
        ExpenseSplit s1 = createSplit(exp1, USER_A, new BigDecimal("50.00"));
        ExpenseSplit s2 = createSplit(exp1, USER_B, new BigDecimal("50.00"));

        UUID exp2 = UUID.randomUUID();
        SharedExpense e2 = createExpense(exp2, USER_A, new BigDecimal("80.00"));
        ExpenseSplit s3 = createSplit(exp2, USER_B, new BigDecimal("40.00"));
        ExpenseSplit s4 = createSplit(exp2, USER_C, new BigDecimal("40.00"));

        GroupFinancialSummary summary = calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A, USER_B, USER_C),
                List.of(e1, e2),
                List.of(s1, s2, s3, s4)
        );

        MemberFinancialSummary a = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_A)).findFirst().get();
        MemberFinancialSummary b = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_B)).findFirst().get();
        MemberFinancialSummary c = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_C)).findFirst().get();

        assertThat(a.totalPaid()).isEqualByComparingTo("180.00");
        assertThat(a.totalOwed()).isEqualByComparingTo("50.00");
        assertThat(a.netBalance()).isEqualByComparingTo("130.00");

        assertThat(b.totalPaid()).isEqualByComparingTo("0.00");
        assertThat(b.totalOwed()).isEqualByComparingTo("90.00");
        assertThat(b.netBalance()).isEqualByComparingTo("-90.00");

        assertThat(c.totalPaid()).isEqualByComparingTo("0.00");
        assertThat(c.totalOwed()).isEqualByComparingTo("40.00");
        assertThat(c.netBalance()).isEqualByComparingTo("-40.00");
    }

    @Test
    @DisplayName("Payer excluded from participants receives full credit without owed deduction")
    void calculateGroupBalances_payerExcludedFromParticipants_returnsCorrectBalances() {
        UUID exp1 = UUID.randomUUID();
        SharedExpense e1 = createExpense(exp1, USER_A, new BigDecimal("100.00"));
        ExpenseSplit s1 = createSplit(exp1, USER_B, new BigDecimal("50.00"));
        ExpenseSplit s2 = createSplit(exp1, USER_C, new BigDecimal("50.00"));

        GroupFinancialSummary summary = calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A, USER_B, USER_C),
                List.of(e1),
                List.of(s1, s2)
        );

        MemberFinancialSummary a = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_A)).findFirst().get();
        assertThat(a.totalPaid()).isEqualByComparingTo("100.00");
        assertThat(a.totalOwed()).isEqualByComparingTo("0.00");
        assertThat(a.netBalance()).isEqualByComparingTo("100.00");
    }

    @Test
    @DisplayName("Exact uneven split distributes odd paise correctly while preserving zero-sum balance")
    void calculateGroupBalances_exactUnevenSplit_returnsZeroSum() {
        UUID exp1 = UUID.randomUUID();
        SharedExpense e1 = createExpense(exp1, USER_A, new BigDecimal("10.00"));
        ExpenseSplit s1 = createSplit(exp1, USER_A, new BigDecimal("3.34"));
        ExpenseSplit s2 = createSplit(exp1, USER_B, new BigDecimal("3.33"));
        ExpenseSplit s3 = createSplit(exp1, USER_C, new BigDecimal("3.33"));

        GroupFinancialSummary summary = calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A, USER_B, USER_C),
                List.of(e1),
                List.of(s1, s2, s3)
        );

        BigDecimal sumOfNetBalances = summary.memberSummaries().stream()
                .map(MemberFinancialSummary::netBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(sumOfNetBalances).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("One-paisa expense with zero-paisa shares conserves exact zero-sum balance")
    void calculateGroupBalances_onePaisaExpenseWithZeroPaisaShares_conservesZeroSum() {
        UUID exp1 = UUID.randomUUID();
        SharedExpense e1 = createExpense(exp1, USER_A, new BigDecimal("0.01"));
        ExpenseSplit s1 = createSplit(exp1, USER_A, new BigDecimal("0.01"));
        ExpenseSplit s2 = createSplit(exp1, USER_B, new BigDecimal("0.00"));

        GroupFinancialSummary summary = calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A, USER_B),
                List.of(e1),
                List.of(s1, s2)
        );

        MemberFinancialSummary a = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_A)).findFirst().get();
        MemberFinancialSummary b = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_B)).findFirst().get();

        assertThat(a.netBalance()).isEqualByComparingTo("0.00");
        assertThat(b.netBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Cumulative financial amounts beyond single expense maximum handled without overflow")
    void calculateGroupBalances_cumulativeAmountsBeyondSingleExpenseMax_handlesWithoutOverflow() {
        BigDecimal largeExpense = new BigDecimal("9999999999.99");
        UUID exp1 = UUID.randomUUID();
        SharedExpense e1 = createExpense(exp1, USER_A, largeExpense);
        ExpenseSplit s1 = createSplit(exp1, USER_A, new BigDecimal("5000000000.00"));
        ExpenseSplit s2 = createSplit(exp1, USER_B, new BigDecimal("4999999999.99"));

        UUID exp2 = UUID.randomUUID();
        SharedExpense e2 = createExpense(exp2, USER_A, largeExpense);
        ExpenseSplit s3 = createSplit(exp2, USER_A, new BigDecimal("5000000000.00"));
        ExpenseSplit s4 = createSplit(exp2, USER_B, new BigDecimal("4999999999.99"));

        GroupFinancialSummary summary = calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A, USER_B),
                List.of(e1, e2),
                List.of(s1, s2, s3, s4)
        );

        assertThat(summary.totalExpenses()).isEqualByComparingTo("19999999999.98");
        MemberFinancialSummary a = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_A)).findFirst().get();
        assertThat(a.totalPaid()).isEqualByComparingTo("19999999999.98");
        assertThat(a.totalOwed()).isEqualByComparingTo("10000000000.00");
        assertThat(a.netBalance()).isEqualByComparingTo("9999999999.98");
    }

    @Test
    @DisplayName("Deterministic member ordering returns members sorted by UUID string")
    void calculateGroupBalances_deterministicMemberOrdering_returnsSortedByUserId() {
        GroupFinancialSummary summary = calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_D, USER_B, USER_C, USER_A),
                Collections.emptyList(),
                Collections.emptyList()
        );

        List<UUID> returnedIds = summary.memberSummaries().stream().map(MemberFinancialSummary::userId).toList();
        assertThat(returnedIds).containsExactly(USER_A, USER_B, USER_C, USER_D);
    }

    @Test
    @DisplayName("Exact zero-sum conservation: task example with 4 members sums to exactly 0.00")
    void calculateGroupBalances_exactZeroSumConservation_sumOfNetBalancesIsZero() {
        // A paid 7000, owes 3000 -> +4000
        // B paid 3000, owes 3000 -> 0
        // C paid 2000, owes 3000 -> -1000
        // D paid 0, owes 3000 -> -3000
        UUID exp1 = UUID.randomUUID();
        SharedExpense e1 = createExpense(exp1, USER_A, new BigDecimal("7000.00"));
        ExpenseSplit s1 = createSplit(exp1, USER_A, new BigDecimal("1750.00"));
        ExpenseSplit s2 = createSplit(exp1, USER_B, new BigDecimal("1750.00"));
        ExpenseSplit s3 = createSplit(exp1, USER_C, new BigDecimal("1750.00"));
        ExpenseSplit s4 = createSplit(exp1, USER_D, new BigDecimal("1750.00"));

        UUID exp2 = UUID.randomUUID();
        SharedExpense e2 = createExpense(exp2, USER_B, new BigDecimal("3000.00"));
        ExpenseSplit s5 = createSplit(exp2, USER_A, new BigDecimal("750.00"));
        ExpenseSplit s6 = createSplit(exp2, USER_B, new BigDecimal("750.00"));
        ExpenseSplit s7 = createSplit(exp2, USER_C, new BigDecimal("750.00"));
        ExpenseSplit s8 = createSplit(exp2, USER_D, new BigDecimal("750.00"));

        UUID exp3 = UUID.randomUUID();
        SharedExpense e3 = createExpense(exp3, USER_C, new BigDecimal("2000.00"));
        ExpenseSplit s9 = createSplit(exp3, USER_A, new BigDecimal("500.00"));
        ExpenseSplit s10 = createSplit(exp3, USER_B, new BigDecimal("500.00"));
        ExpenseSplit s11 = createSplit(exp3, USER_C, new BigDecimal("500.00"));
        ExpenseSplit s12 = createSplit(exp3, USER_D, new BigDecimal("500.00"));

        GroupFinancialSummary summary = calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A, USER_B, USER_C, USER_D),
                List.of(e1, e2, e3),
                List.of(s1, s2, s3, s4, s5, s6, s7, s8, s9, s10, s11, s12)
        );

        MemberFinancialSummary a = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_A)).findFirst().get();
        MemberFinancialSummary b = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_B)).findFirst().get();
        MemberFinancialSummary c = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_C)).findFirst().get();
        MemberFinancialSummary d = summary.memberSummaries().stream().filter(m -> m.userId().equals(USER_D)).findFirst().get();

        assertThat(a.netBalance()).isEqualByComparingTo("4000.00");
        assertThat(b.netBalance()).isEqualByComparingTo("0.00");
        assertThat(c.netBalance()).isEqualByComparingTo("-1000.00");
        assertThat(d.netBalance()).isEqualByComparingTo("-3000.00");

        BigDecimal totalNet = summary.memberSummaries().stream()
                .map(MemberFinancialSummary::netBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalNet).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Invalid persisted share totals throws IllegalStateException")
    void calculateGroupBalances_invalidPersistedShareTotals_throwsIllegalStateException() {
        UUID exp1 = UUID.randomUUID();
        SharedExpense e1 = createExpense(exp1, USER_A, new BigDecimal("100.00"));
        ExpenseSplit s1 = createSplit(exp1, USER_A, new BigDecimal("50.00"));
        ExpenseSplit s2 = createSplit(exp1, USER_B, new BigDecimal("49.99")); // sum = 99.99 != 100.00

        assertThatThrownBy(() -> calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A, USER_B),
                List.of(e1),
                List.of(s1, s2)
        )).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Financial integrity validation failed");
    }

    @Test
    @DisplayName("Unknown payer or participant throws IllegalStateException")
    void calculateGroupBalances_unknownPayerOrParticipant_throwsIllegalStateException() {
        UUID unknownUser = UUID.randomUUID();
        UUID exp1 = UUID.randomUUID();
        SharedExpense e1 = createExpense(exp1, unknownUser, new BigDecimal("100.00"));
        ExpenseSplit s1 = createSplit(exp1, USER_A, new BigDecimal("100.00"));

        assertThatThrownBy(() -> calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A),
                List.of(e1),
                List.of(s1)
        )).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Financial integrity validation failed");
    }

    @Test
    @DisplayName("Cross-group financial data rejection throws IllegalStateException")
    void calculateGroupBalances_crossGroupFinancialData_throwsIllegalStateException() {
        UUID foreignGroup = UUID.randomUUID();
        UUID exp1 = UUID.randomUUID();
        SharedExpense e1 = new SharedExpense(foreignGroup, USER_A, "Foreign", new BigDecimal("100.00"), LocalDate.now());
        e1.setId(exp1);
        ExpenseSplit s1 = createSplit(exp1, USER_A, new BigDecimal("100.00"));

        assertThatThrownBy(() -> calculator.calculateGroupBalances(
                GROUP_ID,
                List.of(USER_A),
                List.of(e1),
                List.of(s1)
        )).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Financial integrity validation failed");
    }
}
