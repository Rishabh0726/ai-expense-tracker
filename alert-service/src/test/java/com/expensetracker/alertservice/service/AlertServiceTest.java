package com.expensetracker.alertservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expensetracker.alertservice.dto.AlertResponse;
import com.expensetracker.alertservice.entity.Alert;
import com.expensetracker.alertservice.entity.AlertType;
import com.expensetracker.alertservice.entity.Budget;
import com.expensetracker.alertservice.entity.ExpenseCategory;
import com.expensetracker.alertservice.exception.AccessDeniedException;
import com.expensetracker.alertservice.exception.InvalidRequestException;
import com.expensetracker.alertservice.exception.ResourceNotFoundException;
import com.expensetracker.alertservice.repository.AlertRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AlertServiceTest {

    @Mock
    private AlertRepository alertRepository;

    private AlertService alertService;
    private UUID userId;
    private Budget budget;

    @BeforeEach
    void setUp() {
        alertService = new AlertService(alertRepository);
        userId = UUID.randomUUID();
        budget = new Budget(
                UUID.randomUUID(),
                userId,
                ExpenseCategory.FOOD,
                new BigDecimal("5000.00"),
                "2026-11",
                LocalDateTime.now()
        );
    }

    @Test
    void getAlerts_allAlerts_returnsUserAlerts() {
        Alert a1 = new Alert(UUID.randomUUID(), userId, budget, "50% reached", AlertType.THRESHOLD_50, LocalDateTime.now());
        Alert a2 = new Alert(UUID.randomUUID(), userId, budget, "80% reached", AlertType.THRESHOLD_80, LocalDateTime.now());

        when(alertRepository.findAllByUserIdOrderByTriggeredAtDescIdDesc(userId.toString()))
                .thenReturn(List.of(a2, a1));

        List<AlertResponse> alerts = alertService.getAlerts(userId, false);

        assertThat(alerts).hasSize(2);
        assertThat(alerts.get(0).alertType()).isEqualTo(AlertType.THRESHOLD_80);
        assertThat(alerts.get(1).alertType()).isEqualTo(AlertType.THRESHOLD_50);
    }

    @Test
    void getAlerts_unreadOnly_callsFilteredRepositoryMethod() {
        Alert a1 = new Alert(UUID.randomUUID(), userId, budget, "50% reached", AlertType.THRESHOLD_50, LocalDateTime.now());

        when(alertRepository.findAllByUserIdAndIsReadOrderByTriggeredAtDescIdDesc(userId.toString(), false))
                .thenReturn(List.of(a1));

        List<AlertResponse> alerts = alertService.getAlerts(userId, true);

        assertThat(alerts).hasSize(1);
        verify(alertRepository).findAllByUserIdAndIsReadOrderByTriggeredAtDescIdDesc(userId.toString(), false);
    }

    @Test
    void markAlertAsRead_validOwner_marksReadAndReturns() {
        UUID alertId = UUID.randomUUID();
        Alert a1 = new Alert(alertId, userId, budget, "50% reached", AlertType.THRESHOLD_50, LocalDateTime.now());
        assertThat(a1.isRead()).isFalse();

        when(alertRepository.findById(alertId.toString()))
                .thenReturn(Optional.of(a1));
        when(alertRepository.save(any(Alert.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        AlertResponse response = alertService.markAlertAsRead(userId, alertId);

        assertThat(response).isNotNull();
        assertThat(response.isRead()).isTrue();
        assertThat(a1.isRead()).isTrue();
    }

    @Test
    void markAlertAsRead_crossUserAccess_throwsAccessDeniedException() {
        UUID alertId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        Alert a1 = new Alert(alertId, otherUserId, budget, "50% reached", AlertType.THRESHOLD_50, LocalDateTime.now());

        when(alertRepository.findById(alertId.toString()))
                .thenReturn(Optional.of(a1));

        assertThatThrownBy(() -> alertService.markAlertAsRead(userId, alertId))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("does not own alert");
    }

    @Test
    void markAlertAsRead_notFound_throwsResourceNotFoundException() {
        UUID alertId = UUID.randomUUID();
        when(alertRepository.findById(alertId.toString()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> alertService.markAlertAsRead(userId, alertId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("not found");
    }
}
