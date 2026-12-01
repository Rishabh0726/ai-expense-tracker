package com.expensetracker.alertservice.service;

import com.expensetracker.alertservice.entity.AlertType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

public final class ThresholdCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal THRESHOLD_50_PCT = BigDecimal.valueOf(50);
    private static final BigDecimal THRESHOLD_80_PCT = BigDecimal.valueOf(80);
    private static final BigDecimal THRESHOLD_100_PCT = BigDecimal.valueOf(100);

    private ThresholdCalculator() {
    }

    /**
     * Determines eligible threshold alerts that have not already been generated.
     * Uses exact BigDecimal multiplication:
     *   committedTotal * 100 >= monthlyLimit * thresholdPercentage
     * Zero floating-point and zero rounded percentage calculations.
     */
    public static List<AlertType> determineNewAlerts(
            BigDecimal committedTotal,
            BigDecimal monthlyLimit,
            Set<AlertType> existingAlertTypes) {
        if (committedTotal == null || monthlyLimit == null) {
            return Collections.emptyList();
        }
        if (committedTotal.compareTo(BigDecimal.ZERO) <= 0 || monthlyLimit.compareTo(BigDecimal.ZERO) <= 0) {
            return Collections.emptyList();
        }

        Set<AlertType> existing = existingAlertTypes != null ? existingAlertTypes : Collections.emptySet();
        List<AlertType> newAlerts = new ArrayList<>();

        BigDecimal totalScaled = committedTotal.multiply(HUNDRED);

        // Check 50%
        if (!existing.contains(AlertType.THRESHOLD_50)) {
            BigDecimal limitAt50 = monthlyLimit.multiply(THRESHOLD_50_PCT);
            if (totalScaled.compareTo(limitAt50) >= 0) {
                newAlerts.add(AlertType.THRESHOLD_50);
            }
        }

        // Check 80%
        if (!existing.contains(AlertType.THRESHOLD_80)) {
            BigDecimal limitAt80 = monthlyLimit.multiply(THRESHOLD_80_PCT);
            if (totalScaled.compareTo(limitAt80) >= 0) {
                newAlerts.add(AlertType.THRESHOLD_80);
            }
        }

        // Check 100%
        if (!existing.contains(AlertType.THRESHOLD_100)) {
            BigDecimal limitAt100 = monthlyLimit.multiply(THRESHOLD_100_PCT);
            if (totalScaled.compareTo(limitAt100) >= 0) {
                newAlerts.add(AlertType.THRESHOLD_100);
            }
        }

        return newAlerts;
    }

    public static String buildAlertMessage(AlertType alertType, String category, String month, BigDecimal monthlyLimit) {
        int pct = switch (alertType) {
            case THRESHOLD_50 -> 50;
            case THRESHOLD_80 -> 80;
            case THRESHOLD_100 -> 100;
        };
        return String.format("You have reached %d%% of your %s budget for %s (Limit: %.2f INR)",
                pct, category, month, monthlyLimit);
    }
}
