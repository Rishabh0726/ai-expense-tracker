package com.expensetracker.alertservice.service;

import com.expensetracker.alertservice.dto.AlertResponse;
import com.expensetracker.alertservice.entity.Alert;
import com.expensetracker.alertservice.exception.AccessDeniedException;
import com.expensetracker.alertservice.exception.InvalidRequestException;
import com.expensetracker.alertservice.exception.ResourceNotFoundException;
import com.expensetracker.alertservice.repository.AlertRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AlertService {

    private final AlertRepository alertRepository;

    public AlertService(AlertRepository alertRepository) {
        this.alertRepository = alertRepository;
    }

    @Transactional(readOnly = true)
    public List<AlertResponse> getAlerts(UUID userId, boolean unreadOnly) {
        if (userId == null) {
            throw new InvalidRequestException("User ID is required");
        }

        List<Alert> alerts;
        if (unreadOnly) {
            alerts = alertRepository.findAllByUserIdAndIsReadOrderByTriggeredAtDescIdDesc(userId.toString(), false);
        } else {
            alerts = alertRepository.findAllByUserIdOrderByTriggeredAtDescIdDesc(userId.toString());
        }

        return alerts.stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public AlertResponse markAlertAsRead(UUID userId, UUID alertId) {
        if (userId == null) {
            throw new InvalidRequestException("User ID is required");
        }
        if (alertId == null) {
            throw new InvalidRequestException("Alert ID is required");
        }

        Alert alert = alertRepository.findById(alertId.toString())
                .orElseThrow(() -> new ResourceNotFoundException("Alert not found with id: " + alertId));

        if (!alert.getUserId().equals(userId)) {
            throw new AccessDeniedException("User does not own alert with id: " + alertId);
        }

        alert.setRead(true);
        Alert saved = alertRepository.save(alert);
        return toResponse(saved);
    }

    private AlertResponse toResponse(Alert alert) {
        return new AlertResponse(
                alert.getId(),
                alert.getUserId(),
                alert.getBudget().getId(),
                alert.getMessage(),
                alert.getAlertType(),
                alert.getTriggeredAt(),
                alert.isRead()
        );
    }
}
