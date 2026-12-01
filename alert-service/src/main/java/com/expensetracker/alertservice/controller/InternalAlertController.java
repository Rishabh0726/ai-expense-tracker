package com.expensetracker.alertservice.controller;

import com.expensetracker.alertservice.dto.AlertEvaluationRequest;
import com.expensetracker.alertservice.service.AlertEvaluationService;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/alerts")
@Hidden
public class InternalAlertController {

    private static final Logger log = LoggerFactory.getLogger(InternalAlertController.class);

    private final AlertEvaluationService alertEvaluationService;

    public InternalAlertController(AlertEvaluationService alertEvaluationService) {
        this.alertEvaluationService = alertEvaluationService;
    }

    @PostMapping("/evaluate")
    public ResponseEntity<Void> evaluateAlerts(@Valid @RequestBody AlertEvaluationRequest request) {
        log.info("Received internal alert evaluation: userId={}, category={}, month={}, total={}",
                request.userId(), request.category(), request.month(), request.committedTotal());

        alertEvaluationService.evaluateCommittedTotal(
                request.userId(),
                request.category(),
                request.month(),
                request.committedTotal(),
                request.evaluatedAt()
        );

        return ResponseEntity.ok().build();
    }
}
