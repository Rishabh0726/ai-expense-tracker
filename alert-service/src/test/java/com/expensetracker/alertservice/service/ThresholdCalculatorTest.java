package com.expensetracker.alertservice.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.expensetracker.alertservice.entity.AlertType;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ThresholdCalculatorTest {

    @Test
    void determineNewAlerts_spendingBelow50_returnsEmpty() {
        BigDecimal limit = new BigDecimal("10000.00");
        BigDecimal spent = new BigDecimal("4999.99");

        List<AlertType> alerts = ThresholdCalculator.determineNewAlerts(spent, limit, Collections.emptySet());

        assertThat(alerts).isEmpty();
    }

    @Test
    void determineNewAlerts_exact50_returnsThreshold50() {
        BigDecimal limit = new BigDecimal("10000.00");
        BigDecimal spent = new BigDecimal("5000.00");

        List<AlertType> alerts = ThresholdCalculator.determineNewAlerts(spent, limit, Collections.emptySet());

        assertThat(alerts).containsExactly(AlertType.THRESHOLD_50);
    }

    @Test
    void determineNewAlerts_exact80_crosses50And80() {
        BigDecimal limit = new BigDecimal("10000.00");
        BigDecimal spent = new BigDecimal("8000.00");

        List<AlertType> alerts = ThresholdCalculator.determineNewAlerts(spent, limit, Collections.emptySet());

        assertThat(alerts).containsExactly(AlertType.THRESHOLD_50, AlertType.THRESHOLD_80);
    }

    @Test
    void determineNewAlerts_exact100_crossesAllThree() {
        BigDecimal limit = new BigDecimal("10000.00");
        BigDecimal spent = new BigDecimal("10000.00");

        List<AlertType> alerts = ThresholdCalculator.determineNewAlerts(spent, limit, Collections.emptySet());

        assertThat(alerts).containsExactly(AlertType.THRESHOLD_50, AlertType.THRESHOLD_80, AlertType.THRESHOLD_100);
    }

    @Test
    void determineNewAlerts_above100_returnsAllThree() {
        BigDecimal limit = new BigDecimal("10000.00");
        BigDecimal spent = new BigDecimal("15000.00");

        List<AlertType> alerts = ThresholdCalculator.determineNewAlerts(spent, limit, Collections.emptySet());

        assertThat(alerts).containsExactly(AlertType.THRESHOLD_50, AlertType.THRESHOLD_80, AlertType.THRESHOLD_100);
    }

    @Test
    void determineNewAlerts_existingAlertsDeduplicated() {
        BigDecimal limit = new BigDecimal("10000.00");
        BigDecimal spent = new BigDecimal("8500.00");

        // THRESHOLD_50 already exists
        List<AlertType> alerts = ThresholdCalculator.determineNewAlerts(spent, limit, Set.of(AlertType.THRESHOLD_50));

        assertThat(alerts).containsExactly(AlertType.THRESHOLD_80);
    }

    @Test
    void determineNewAlerts_allAlreadyGenerated_returnsEmpty() {
        BigDecimal limit = new BigDecimal("10000.00");
        BigDecimal spent = new BigDecimal("12000.00");

        List<AlertType> alerts = ThresholdCalculator.determineNewAlerts(
                spent, limit, Set.of(AlertType.THRESHOLD_50, AlertType.THRESHOLD_80, AlertType.THRESHOLD_100));

        assertThat(alerts).isEmpty();
    }

    @Test
    void determineNewAlerts_zeroSpending_returnsEmpty() {
        BigDecimal limit = new BigDecimal("10000.00");
        BigDecimal spent = BigDecimal.ZERO;

        List<AlertType> alerts = ThresholdCalculator.determineNewAlerts(spent, limit, Collections.emptySet());

        assertThat(alerts).isEmpty();
    }

    @Test
    void determineNewAlerts_justBelow80_doesNotTrigger80() {
        BigDecimal limit = new BigDecimal("1000.00");
        BigDecimal spent = new BigDecimal("799.99");

        List<AlertType> alerts = ThresholdCalculator.determineNewAlerts(spent, limit, Collections.emptySet());

        assertThat(alerts).containsExactly(AlertType.THRESHOLD_50);
    }

    @Test
    void determineNewAlerts_fractionalPaiseExactComparison_handlesCorrectly() {
        BigDecimal limit = new BigDecimal("333.33");
        // 50% of 333.33 is 166.665. 166.67 * 100 = 16667. 333.33 * 50 = 16666.5. 16667 >= 16666.5 -> true
        BigDecimal spent1 = new BigDecimal("166.67");
        List<AlertType> alerts1 = ThresholdCalculator.determineNewAlerts(spent1, limit, Collections.emptySet());
        assertThat(alerts1).containsExactly(AlertType.THRESHOLD_50);

        // 166.66 * 100 = 16666 < 16666.5 -> false
        BigDecimal spent2 = new BigDecimal("166.66");
        List<AlertType> alerts2 = ThresholdCalculator.determineNewAlerts(spent2, limit, Collections.emptySet());
        assertThat(alerts2).isEmpty();
    }

    @Test
    void determineNewAlerts_largeAggregateValues_handlesWithoutOverflow() {
        BigDecimal limit = new BigDecimal("100000000000.00");
        BigDecimal spent = new BigDecimal("85000000000.00");

        List<AlertType> alerts = ThresholdCalculator.determineNewAlerts(spent, limit, Collections.emptySet());

        assertThat(alerts).containsExactly(AlertType.THRESHOLD_50, AlertType.THRESHOLD_80);
    }

    @Test
    void buildAlertMessage_formatsExpectedMessage() {
        String msg50 = ThresholdCalculator.buildAlertMessage(AlertType.THRESHOLD_50, "FOOD", "2026-11", new BigDecimal("5000.00"));
        assertThat(msg50).contains("50% of your FOOD budget for 2026-11 (Limit: 5000.00 INR)");

        String msg100 = ThresholdCalculator.buildAlertMessage(AlertType.THRESHOLD_100, "TRANSPORT", "2026-11", new BigDecimal("2000.00"));
        assertThat(msg100).contains("100% of your TRANSPORT budget for 2026-11 (Limit: 2000.00 INR)");
    }
}
