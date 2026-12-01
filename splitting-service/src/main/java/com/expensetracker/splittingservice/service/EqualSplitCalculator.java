package com.expensetracker.splittingservice.service;

import com.expensetracker.splittingservice.dto.ParticipantSplit;
import com.expensetracker.splittingservice.exception.InvalidRequestException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class EqualSplitCalculator {

    public static final BigDecimal MIN_AMOUNT = new BigDecimal("0.01");
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");
    public static final int MAX_SCALE = 2;

    public List<ParticipantSplit> calculateEqualSplit(BigDecimal amount, Collection<UUID> participantIds) {
        validateAmount(amount);
        List<UUID> validatedSortedParticipants = validateAndSortParticipants(participantIds);

        BigDecimal scaledAmount = amount.setScale(MAX_SCALE, RoundingMode.UNNECESSARY);
        long totalPaise = scaledAmount.movePointRight(MAX_SCALE).longValueExact();
        int participantCount = validatedSortedParticipants.size();

        long quotient = totalPaise / participantCount;
        long remainder = totalPaise % participantCount;

        List<ParticipantSplit> splits = new ArrayList<>(participantCount);
        long totalAllocatedPaise = 0L;

        for (int i = 0; i < participantCount; i++) {
            long allocatedPaise = quotient + (i < remainder ? 1L : 0L);
            totalAllocatedPaise += allocatedPaise;
            BigDecimal shareAmount = BigDecimal.valueOf(allocatedPaise).movePointLeft(MAX_SCALE);
            splits.add(new ParticipantSplit(validatedSortedParticipants.get(i), shareAmount));
        }

        if (totalAllocatedPaise != totalPaise) {
            throw new IllegalStateException(
                    "Split calculation error: allocated paise (" + totalAllocatedPaise +
                            ") does not equal total paise (" + totalPaise + ")");
        }

        BigDecimal sumOfShares = splits.stream()
                .map(ParticipantSplit::amountOwed)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (sumOfShares.compareTo(scaledAmount) != 0) {
            throw new IllegalStateException(
                    "Split calculation error: sum of shares (" + sumOfShares +
                            ") does not match original amount (" + scaledAmount + ")");
        }

        return splits;
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null) {
            throw new InvalidRequestException("Amount is required");
        }
        if (amount.compareTo(MIN_AMOUNT) < 0) {
            throw new InvalidRequestException("Amount must be greater than 0");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidRequestException("Amount exceeds maximum allowed limit of " + MAX_AMOUNT);
        }
        if (amount.scale() > MAX_SCALE && amount.stripTrailingZeros().scale() > MAX_SCALE) {
            throw new InvalidRequestException("Amount must have at most " + MAX_SCALE + " decimal places");
        }
    }

    private List<UUID> validateAndSortParticipants(Collection<UUID> participantIds) {
        if (participantIds == null || participantIds.isEmpty()) {
            throw new InvalidRequestException("Participant IDs list cannot be null or empty");
        }

        Set<UUID> seen = new HashSet<>();
        for (UUID id : participantIds) {
            if (id == null) {
                throw new InvalidRequestException("Participant ID cannot be null");
            }
            if (!seen.add(id)) {
                throw new InvalidRequestException("Duplicate participant ID found: " + id);
            }
        }

        return participantIds.stream()
                .sorted(Comparator.comparing(UUID::toString))
                .toList();
    }
}
