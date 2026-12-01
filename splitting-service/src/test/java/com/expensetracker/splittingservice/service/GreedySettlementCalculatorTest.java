package com.expensetracker.splittingservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GreedySettlementCalculatorTest {

    private GreedySettlementCalculator calculator;

    private static final UUID USER_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID USER_B = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID USER_C = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID USER_D = UUID.fromString("44444444-4444-4444-4444-444444444444");

    @BeforeEach
    void setUp() {
        calculator = new GreedySettlementCalculator();
    }

    @Test
    @DisplayName("All balances zero returns empty settlement list")
    void calculateSettlements_allBalancesZero_returnsEmptyList() {
        Map<UUID, BigDecimal> balances = Map.of(
                USER_A, new BigDecimal("0.00"),
                USER_B, new BigDecimal("0.00")
        );

        List<RawSettlement> settlements = calculator.calculateSettlements(balances);
        assertThat(settlements).isEmpty();
    }

    @Test
    @DisplayName("Single debtor and creditor returns exactly one matching settlement")
    void calculateSettlements_singleDebtorAndCreditor_returnsSingleSettlement() {
        Map<UUID, BigDecimal> balances = Map.of(
                USER_A, new BigDecimal("50.00"),
                USER_B, new BigDecimal("-50.00")
        );

        List<RawSettlement> settlements = calculator.calculateSettlements(balances);
        assertThat(settlements).hasSize(1);
        RawSettlement s = settlements.get(0);
        assertThat(s.fromUserId()).isEqualTo(USER_B);
        assertThat(s.toUserId()).isEqualTo(USER_A);
        assertThat(s.amount()).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("Multiple debtors and one creditor settles debt to single creditor")
    void calculateSettlements_multipleDebtorsAndOneCreditor_returnsMultipleSettlements() {
        Map<UUID, BigDecimal> balances = Map.of(
                USER_A, new BigDecimal("100.00"),
                USER_B, new BigDecimal("-60.00"),
                USER_C, new BigDecimal("-40.00")
        );

        List<RawSettlement> settlements = calculator.calculateSettlements(balances);
        assertThat(settlements).hasSize(2);

        // Largest debtor (B: 60) matched first with A
        assertThat(settlements.get(0).fromUserId()).isEqualTo(USER_B);
        assertThat(settlements.get(0).toUserId()).isEqualTo(USER_A);
        assertThat(settlements.get(0).amount()).isEqualByComparingTo("60.00");

        // Next debtor (C: 40) matched with remaining A
        assertThat(settlements.get(1).fromUserId()).isEqualTo(USER_C);
        assertThat(settlements.get(1).toUserId()).isEqualTo(USER_A);
        assertThat(settlements.get(1).amount()).isEqualByComparingTo("40.00");
    }

    @Test
    @DisplayName("One debtor and multiple creditors settles from single debtor to creditors")
    void calculateSettlements_oneDebtorAndMultipleCreditors_returnsMultipleSettlements() {
        Map<UUID, BigDecimal> balances = Map.of(
                USER_A, new BigDecimal("-100.00"),
                USER_B, new BigDecimal("70.00"),
                USER_C, new BigDecimal("30.00")
        );

        List<RawSettlement> settlements = calculator.calculateSettlements(balances);
        assertThat(settlements).hasSize(2);

        // Largest creditor (B: 70) matched first with A
        assertThat(settlements.get(0).fromUserId()).isEqualTo(USER_A);
        assertThat(settlements.get(0).toUserId()).isEqualTo(USER_B);
        assertThat(settlements.get(0).amount()).isEqualByComparingTo("70.00");

        // Next creditor (C: 30) matched with remaining A
        assertThat(settlements.get(1).fromUserId()).isEqualTo(USER_A);
        assertThat(settlements.get(1).toUserId()).isEqualTo(USER_C);
        assertThat(settlements.get(1).amount()).isEqualByComparingTo("30.00");
    }

    @Test
    @DisplayName("Multiple debtors and multiple creditors settle completely (Task 3 example)")
    void calculateSettlements_multipleDebtorsAndMultipleCreditors_settlesCompletely() {
        // A: +4000.00, B: 0.00, C: -1000.00, D: -3000.00
        Map<UUID, BigDecimal> balances = Map.of(
                USER_A, new BigDecimal("4000.00"),
                USER_B, new BigDecimal("0.00"),
                USER_C, new BigDecimal("-1000.00"),
                USER_D, new BigDecimal("-3000.00")
        );

        List<RawSettlement> settlements = calculator.calculateSettlements(balances);
        assertThat(settlements).hasSize(2);

        // D (3000) pays A (3000)
        assertThat(settlements.get(0).fromUserId()).isEqualTo(USER_D);
        assertThat(settlements.get(0).toUserId()).isEqualTo(USER_A);
        assertThat(settlements.get(0).amount()).isEqualByComparingTo("3000.00");

        // C (1000) pays A (1000)
        assertThat(settlements.get(1).fromUserId()).isEqualTo(USER_C);
        assertThat(settlements.get(1).toUserId()).isEqualTo(USER_A);
        assertThat(settlements.get(1).amount()).isEqualByComparingTo("1000.00");
    }

    @Test
    @DisplayName("Equal value tie-breaking uses deterministic UUID ordering")
    void calculateSettlements_equalValueTieBreaking_deterministicOrderByUuid() {
        // Debtor 1 (USER_B: 2222...) owes 50.00, Debtor 2 (USER_C: 3333...) owes 50.00
        // USER_A (1111...) receives 100.00
        // USER_B < USER_C lexicographically, so USER_B is matched first
        Map<UUID, BigDecimal> balances = Map.of(
                USER_A, new BigDecimal("100.00"),
                USER_B, new BigDecimal("-50.00"),
                USER_C, new BigDecimal("-50.00")
        );

        List<RawSettlement> settlements = calculator.calculateSettlements(balances);
        assertThat(settlements).hasSize(2);
        assertThat(settlements.get(0).fromUserId()).isEqualTo(USER_B);
        assertThat(settlements.get(1).fromUserId()).isEqualTo(USER_C);
    }

    @Test
    @DisplayName("One-paisa settlement handles minimum currency unit accurately")
    void calculateSettlements_onePaisaSettlement_handlesMinimumCurrencyUnit() {
        Map<UUID, BigDecimal> balances = Map.of(
                USER_A, new BigDecimal("0.01"),
                USER_B, new BigDecimal("-0.01")
        );

        List<RawSettlement> settlements = calculator.calculateSettlements(balances);
        assertThat(settlements).hasSize(1);
        assertThat(settlements.get(0).amount()).isEqualByComparingTo("0.01");
    }

    @Test
    @DisplayName("No negative or zero transfer amounts are generated")
    void calculateSettlements_noNegativeOrZeroTransfers_allAmountsPositive() {
        Map<UUID, BigDecimal> balances = Map.of(
                USER_A, new BigDecimal("150.00"),
                USER_B, new BigDecimal("50.00"),
                USER_C, new BigDecimal("-120.00"),
                USER_D, new BigDecimal("-80.00")
        );

        List<RawSettlement> settlements = calculator.calculateSettlements(balances);
        assertThat(settlements).isNotEmpty();
        for (RawSettlement s : settlements) {
            assertThat(s.amount()).isGreaterThan(BigDecimal.ZERO);
        }
    }

    @Test
    @DisplayName("No self-transfers are suggested")
    void calculateSettlements_noSelfTransfers_senderAndReceiverAreDifferent() {
        Map<UUID, BigDecimal> balances = Map.of(
                USER_A, new BigDecimal("100.00"),
                USER_B, new BigDecimal("-100.00")
        );

        List<RawSettlement> settlements = calculator.calculateSettlements(balances);
        for (RawSettlement s : settlements) {
            assertThat(s.fromUserId()).isNotEqualTo(s.toUserId());
        }
    }

    @Test
    @DisplayName("Input order independence produces identical settlement results")
    void calculateSettlements_inputOrderIndependence_producesIdenticalResults() {
        Map<UUID, BigDecimal> m1 = new LinkedHashMap<>();
        m1.put(USER_A, new BigDecimal("100.00"));
        m1.put(USER_B, new BigDecimal("-40.00"));
        m1.put(USER_C, new BigDecimal("-60.00"));

        Map<UUID, BigDecimal> m2 = new LinkedHashMap<>();
        m2.put(USER_C, new BigDecimal("-60.00"));
        m2.put(USER_A, new BigDecimal("100.00"));
        m2.put(USER_B, new BigDecimal("-40.00"));

        List<RawSettlement> r1 = calculator.calculateSettlements(m1);
        List<RawSettlement> r2 = calculator.calculateSettlements(m2);

        assertThat(r1).isEqualTo(r2);
    }

    @Test
    @DisplayName("Original input map remains unchanged during calculation")
    void calculateSettlements_originalInputRemainsUnchanged_immutability() {
        Map<UUID, BigDecimal> balances = new HashMap<>();
        balances.put(USER_A, new BigDecimal("100.00"));
        balances.put(USER_B, new BigDecimal("-100.00"));

        Map<UUID, BigDecimal> copy = new HashMap<>(balances);
        calculator.calculateSettlements(balances);

        assertThat(balances).isEqualTo(copy);
    }

    @Test
    @DisplayName("Hypothetical application of all suggestions reduces every balance to zero")
    void calculateSettlements_hypotheticalSettlement_reducesAllBalancesToZero() {
        Map<UUID, BigDecimal> balances = Map.of(
                USER_A, new BigDecimal("250.00"),
                USER_B, new BigDecimal("150.00"),
                USER_C, new BigDecimal("-300.00"),
                USER_D, new BigDecimal("-100.00")
        );

        List<RawSettlement> settlements = calculator.calculateSettlements(balances);

        Map<UUID, BigDecimal> simulatedBalances = new HashMap<>(balances);
        for (RawSettlement s : settlements) {
            simulatedBalances.compute(s.fromUserId(), (k, v) -> v.add(s.amount())); // debtor pays
            simulatedBalances.compute(s.toUserId(), (k, v) -> v.subtract(s.amount())); // creditor receives
        }

        for (BigDecimal bal : simulatedBalances.values()) {
            assertThat(bal).isEqualByComparingTo("0.00");
        }
    }

    @Test
    @DisplayName("Invalid non-zero-sum input throws IllegalArgumentException")
    void calculateSettlements_invalidNonZeroSumInput_throwsIllegalArgumentException() {
        Map<UUID, BigDecimal> balances = Map.of(
                USER_A, new BigDecimal("100.00"),
                USER_B, new BigDecimal("-50.00") // sum = 50.00 != 0
        );

        assertThatThrownBy(() -> calculator.calculateSettlements(balances))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sum of net balances must equal zero");
    }

    @Test
    @DisplayName("Large cumulative balances exceeding Long.MAX_VALUE are handled safely with BigDecimal")
    void calculateSettlements_largeCumulativeBalancesBeyondLongMax_handlesWithoutOverflow() {
        // Long.MAX_VALUE is ~9.22e18. In paise, 1e18 INR exceeds Long.MAX_VALUE paise (1e20 paise).
        BigDecimal hugeAmount = new BigDecimal("1000000000000000000.00");
        Map<UUID, BigDecimal> balances = Map.of(
                USER_A, hugeAmount,
                USER_B, hugeAmount.negate()
        );

        List<RawSettlement> settlements = calculator.calculateSettlements(balances);
        assertThat(settlements).hasSize(1);
        assertThat(settlements.get(0).fromUserId()).isEqualTo(USER_B);
        assertThat(settlements.get(0).toUserId()).isEqualTo(USER_A);
        assertThat(settlements.get(0).amount()).isEqualByComparingTo(hugeAmount);
    }
}
