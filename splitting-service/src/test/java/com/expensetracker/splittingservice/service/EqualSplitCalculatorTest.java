package com.expensetracker.splittingservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.expensetracker.splittingservice.dto.ParticipantSplit;
import com.expensetracker.splittingservice.exception.InvalidRequestException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class EqualSplitCalculatorTest {

    private EqualSplitCalculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new EqualSplitCalculator();
    }

    @Test
    @DisplayName("Exact division splits total amount equally without remainder")
    void calculateEqualSplit_exactDivision_splitsEquallyWithoutRemainder() {
        UUID u1 = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID u2 = UUID.fromString("22222222-2222-2222-2222-222222222222");
        UUID u3 = UUID.fromString("33333333-3333-3333-3333-333333333333");
        UUID u4 = UUID.fromString("44444444-4444-4444-4444-444444444444");

        BigDecimal total = new BigDecimal("100.00");
        List<ParticipantSplit> splits = calculator.calculateEqualSplit(total, List.of(u1, u2, u3, u4));

        assertEquals(4, splits.size());
        for (ParticipantSplit split : splits) {
            assertEquals(new BigDecimal("25.00"), split.amountOwed());
            assertEquals(2, split.amountOwed().scale());
        }

        BigDecimal sum = splits.stream().map(ParticipantSplit::amountOwed).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(total, sum);
    }

    @Test
    @DisplayName("Uneven division allocates remainder paisa to first participant")
    void calculateEqualSplit_unevenDivision_allocatesRemainderCorrectly() {
        UUID u1 = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
        UUID u2 = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
        UUID u3 = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");

        BigDecimal total = new BigDecimal("10.00");
        List<ParticipantSplit> splits = calculator.calculateEqualSplit(total, List.of(u1, u2, u3));

        assertEquals(3, splits.size());
        assertEquals(new BigDecimal("3.34"), splits.get(0).amountOwed());
        assertEquals(new BigDecimal("3.33"), splits.get(1).amountOwed());
        assertEquals(new BigDecimal("3.33"), splits.get(2).amountOwed());

        BigDecimal sum = splits.stream().map(ParticipantSplit::amountOwed).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(total, sum);
    }

    @Test
    @DisplayName("100 INR split among 3 participants produces exact 33.34, 33.33, 33.33 summing to 100.00")
    void calculateEqualSplit_hundredSplitAmongThree_allocatesExactHundred() {
        UUID u1 = UUID.fromString("550e8400-e29b-41d4-a716-446655440001");
        UUID u2 = UUID.fromString("550e8400-e29b-41d4-a716-446655440002");
        UUID u3 = UUID.fromString("550e8400-e29b-41d4-a716-446655440003");

        BigDecimal total = new BigDecimal("100.00");
        List<ParticipantSplit> splits = calculator.calculateEqualSplit(total, List.of(u1, u2, u3));

        assertEquals(3, splits.size());
        assertEquals(new BigDecimal("33.34"), splits.get(0).amountOwed());
        assertEquals(new BigDecimal("33.33"), splits.get(1).amountOwed());
        assertEquals(new BigDecimal("33.33"), splits.get(2).amountOwed());

        BigDecimal sum = splits.stream().map(ParticipantSplit::amountOwed).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(total, sum);
    }

    @Test
    @DisplayName("1 paisa split among multiple participants allocates 0.01 to first and 0.00 to remainder with exact sum")
    void calculateEqualSplit_onePaisaSplitAmongMultiple_allocatesOnePaisaAndZeroes() {
        UUID u1 = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID u2 = UUID.fromString("22222222-2222-2222-2222-222222222222");
        UUID u3 = UUID.fromString("33333333-3333-3333-3333-333333333333");

        BigDecimal total = new BigDecimal("0.01");
        List<ParticipantSplit> splits = calculator.calculateEqualSplit(total, List.of(u1, u2, u3));

        assertEquals(3, splits.size());
        assertEquals(new BigDecimal("0.01"), splits.get(0).amountOwed());
        assertEquals(new BigDecimal("0.00"), splits.get(1).amountOwed());
        assertEquals(new BigDecimal("0.00"), splits.get(2).amountOwed());

        BigDecimal sum = splits.stream().map(ParticipantSplit::amountOwed).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(total, sum);
    }

    @Test
    @DisplayName("Seven participants split allocates remainder accurately and conserves total")
    void calculateEqualSplit_sevenParticipantsSplit_allocatesRemainderAccurately() {
        List<UUID> participants = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            participants.add(UUID.fromString("00000000-0000-0000-0000-00000000000" + i));
        }

        BigDecimal total = new BigDecimal("100.00");
        List<ParticipantSplit> splits = calculator.calculateEqualSplit(total, participants);

        assertEquals(7, splits.size());
        // 10000 / 7 = 1428 remainder 4. First 4 get 14.29, next 3 get 14.28
        for (int i = 0; i < 4; i++) {
            assertEquals(new BigDecimal("14.29"), splits.get(i).amountOwed());
        }
        for (int i = 4; i < 7; i++) {
            assertEquals(new BigDecimal("14.28"), splits.get(i).amountOwed());
        }

        BigDecimal sum = splits.stream().map(ParticipantSplit::amountOwed).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(total, sum);
    }

    @Test
    @DisplayName("Single participant allocates entire expense amount")
    void calculateEqualSplit_singleParticipant_allocatesEntireAmount() {
        UUID u1 = UUID.randomUUID();
        BigDecimal total = new BigDecimal("543.21");

        List<ParticipantSplit> splits = calculator.calculateEqualSplit(total, List.of(u1));

        assertEquals(1, splits.size());
        assertEquals(u1, splits.get(0).userId());
        assertEquals(total, splits.get(0).amountOwed());
    }

    @Test
    @DisplayName("Maximum valid expense amount (9999999999.99) splits correctly and conserves total")
    void calculateEqualSplit_maxValidAmount_allocatesAccurately() {
        UUID u1 = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID u2 = UUID.fromString("22222222-2222-2222-2222-222222222222");
        UUID u3 = UUID.fromString("33333333-3333-3333-3333-333333333333");

        BigDecimal maxAmount = new BigDecimal("9999999999.99");
        List<ParticipantSplit> splits = calculator.calculateEqualSplit(maxAmount, List.of(u1, u2, u3));

        assertEquals(3, splits.size());
        // 999999999999 / 3 = 333333333333 remainder 0
        for (ParticipantSplit split : splits) {
            assertEquals(new BigDecimal("3333333333.33"), split.amountOwed());
        }

        BigDecimal sum = splits.stream().map(ParticipantSplit::amountOwed).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(maxAmount, sum);
    }

    @Test
    @DisplayName("Duplicate participants throw InvalidRequestException")
    void calculateEqualSplit_duplicateParticipants_throwsInvalidRequestException() {
        UUID u1 = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID u2 = UUID.fromString("22222222-2222-2222-2222-222222222222");

        InvalidRequestException ex = assertThrows(InvalidRequestException.class, () ->
                calculator.calculateEqualSplit(new BigDecimal("100.00"), List.of(u1, u2, u1))
        );
        assertTrue(ex.getMessage().contains("Duplicate participant ID"));
    }

    @Test
    @DisplayName("Null participant in list throws InvalidRequestException")
    void calculateEqualSplit_nullParticipantInList_throwsInvalidRequestException() {
        UUID u1 = UUID.fromString("11111111-1111-1111-1111-111111111111");
        List<UUID> list = Arrays.asList(u1, null);

        InvalidRequestException ex = assertThrows(InvalidRequestException.class, () ->
                calculator.calculateEqualSplit(new BigDecimal("100.00"), list)
        );
        assertTrue(ex.getMessage().contains("Participant ID cannot be null"));
    }

    @Test
    @DisplayName("Null or empty participant collection throws InvalidRequestException")
    void calculateEqualSplit_nullOrEmptyParticipantList_throwsInvalidRequestException() {
        assertThrows(InvalidRequestException.class, () ->
                calculator.calculateEqualSplit(new BigDecimal("100.00"), null)
        );
        assertThrows(InvalidRequestException.class, () ->
                calculator.calculateEqualSplit(new BigDecimal("100.00"), Collections.emptyList())
        );
    }

    @Test
    @DisplayName("Null amount throws InvalidRequestException")
    void calculateEqualSplit_nullAmount_throwsInvalidRequestException() {
        UUID u1 = UUID.randomUUID();
        InvalidRequestException ex = assertThrows(InvalidRequestException.class, () ->
                calculator.calculateEqualSplit(null, List.of(u1))
        );
        assertTrue(ex.getMessage().contains("Amount is required"));
    }

    @Test
    @DisplayName("Zero or negative amount throws InvalidRequestException")
    void calculateEqualSplit_zeroOrNegativeAmount_throwsInvalidRequestException() {
        UUID u1 = UUID.randomUUID();
        assertThrows(InvalidRequestException.class, () ->
                calculator.calculateEqualSplit(BigDecimal.ZERO, List.of(u1))
        );
        assertThrows(InvalidRequestException.class, () ->
                calculator.calculateEqualSplit(new BigDecimal("-10.00"), List.of(u1))
        );
    }

    @Test
    @DisplayName("Amount exceeding maximum limit throws InvalidRequestException")
    void calculateEqualSplit_amountExceedingMax_throwsInvalidRequestException() {
        UUID u1 = UUID.randomUUID();
        BigDecimal overMax = new BigDecimal("10000000000.00");

        InvalidRequestException ex = assertThrows(InvalidRequestException.class, () ->
                calculator.calculateEqualSplit(overMax, List.of(u1))
        );
        assertTrue(ex.getMessage().contains("exceeds maximum allowed limit"));
    }

    @Test
    @DisplayName("Amount with excess decimal precision (> 2 decimal places) throws InvalidRequestException")
    void calculateEqualSplit_excessDecimalPrecision_throwsInvalidRequestException() {
        UUID u1 = UUID.randomUUID();

        InvalidRequestException ex1 = assertThrows(InvalidRequestException.class, () ->
                calculator.calculateEqualSplit(new BigDecimal("10.555"), List.of(u1))
        );
        assertTrue(ex1.getMessage().contains("at most 2 decimal places"));

        InvalidRequestException ex2 = assertThrows(InvalidRequestException.class, () ->
                calculator.calculateEqualSplit(new BigDecimal("10.001"), List.of(u1))
        );
        assertTrue(ex2.getMessage().contains("at most 2 decimal places"));
    }

    @Test
    @DisplayName("Deterministic remainder allocation is independent of participant input order")
    void calculateEqualSplit_inputOrderIndependent_producesIdenticalAllocations() {
        UUID uA = UUID.fromString("11111111-aaaa-1111-1111-111111111111");
        UUID uB = UUID.fromString("22222222-bbbb-2222-2222-222222222222");
        UUID uC = UUID.fromString("33333333-cccc-3333-3333-333333333333");

        BigDecimal total = new BigDecimal("10.00");

        // Order 1: A, B, C
        List<ParticipantSplit> splits1 = calculator.calculateEqualSplit(total, List.of(uA, uB, uC));

        // Order 2: C, A, B
        List<ParticipantSplit> splits2 = calculator.calculateEqualSplit(total, List.of(uC, uA, uB));

        // Order 3: B, C, A
        List<ParticipantSplit> splits3 = calculator.calculateEqualSplit(total, List.of(uB, uC, uA));

        assertEquals(splits1.size(), splits2.size());
        assertEquals(splits1.size(), splits3.size());

        for (int i = 0; i < splits1.size(); i++) {
            assertEquals(splits1.get(i).userId(), splits2.get(i).userId());
            assertEquals(splits1.get(i).amountOwed(), splits2.get(i).amountOwed());

            assertEquals(splits1.get(i).userId(), splits3.get(i).userId());
            assertEquals(splits1.get(i).amountOwed(), splits3.get(i).amountOwed());
        }

        // Remainder must strictly go to the lexicographically first participant
        assertEquals(uA, splits1.get(0).userId());
        assertEquals(new BigDecimal("3.34"), splits1.get(0).amountOwed());
        assertEquals(uB, splits1.get(1).userId());
        assertEquals(new BigDecimal("3.33"), splits1.get(1).amountOwed());
        assertEquals(uC, splits1.get(2).userId());
        assertEquals(new BigDecimal("3.33"), splits1.get(2).amountOwed());
    }

    @Test
    @DisplayName("All allocated shares strictly preserve two-decimal scale")
    void calculateEqualSplit_preservesTwoDecimalScale_forEveryShare() {
        UUID u1 = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
        UUID u2 = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");

        BigDecimal total = new BigDecimal("10.00");
        List<ParticipantSplit> splits = calculator.calculateEqualSplit(total, List.of(u1, u2));

        for (ParticipantSplit split : splits) {
            assertEquals(2, split.amountOwed().scale());
        }
    }
}
