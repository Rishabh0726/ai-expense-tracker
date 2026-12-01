package com.expensetracker.alertservice.controller;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expensetracker.alertservice.config.ApplicationConfig;
import com.expensetracker.alertservice.dto.AlertResponse;
import com.expensetracker.alertservice.entity.AlertType;
import com.expensetracker.alertservice.exception.AccessDeniedException;
import com.expensetracker.alertservice.exception.GlobalExceptionHandler;
import com.expensetracker.alertservice.exception.ResourceNotFoundException;
import com.expensetracker.alertservice.security.CustomAccessDeniedHandler;
import com.expensetracker.alertservice.security.CustomAuthenticationEntryPoint;
import com.expensetracker.alertservice.security.InternalServiceAuthFilter;
import com.expensetracker.alertservice.security.JwtConfig;
import com.expensetracker.alertservice.security.SecurityConfig;
import com.expensetracker.alertservice.security.TestJwtHelper;
import com.expensetracker.alertservice.service.AlertService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AlertController.class)
@Import({
        SecurityConfig.class,
        JwtConfig.class,
        ApplicationConfig.class,
        CustomAuthenticationEntryPoint.class,
        CustomAccessDeniedHandler.class,
        InternalServiceAuthFilter.class,
        GlobalExceptionHandler.class
})
@TestPropertySource(properties = {
        "jwt.secret=" + TestJwtHelper.TEST_SECRET,
        "jwt.issuer=" + TestJwtHelper.TEST_ISSUER,
        "jwt.audience=" + TestJwtHelper.TEST_AUDIENCE,
        "internal.service-secret=test-internal-secret-for-testing"
})
class AlertControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AlertService alertService;

    private UUID userId;
    private String token;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        token = TestJwtHelper.generateValidToken(userId);
    }

    @Test
    void getAlerts_userScoped_returns200() throws Exception {
        UUID alertId = UUID.randomUUID();
        AlertResponse response = new AlertResponse(
                alertId,
                userId,
                UUID.randomUUID(),
                "50% of your FOOD budget reached",
                AlertType.THRESHOLD_50,
                LocalDateTime.now(),
                false
        );

        when(alertService.getAlerts(eq(userId), eq(false)))
                .thenReturn(List.of(response));

        mockMvc.perform(get("/api/alerts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(alertId.toString()))
                .andExpect(jsonPath("$[0].alertType").value("THRESHOLD_50"))
                .andExpect(jsonPath("$[0].isRead").value(false));
    }

    @Test
    void getAlerts_unreadOnlyTrue_passesFilter() throws Exception {
        when(alertService.getAlerts(eq(userId), eq(true)))
                .thenReturn(List.of());

        mockMvc.perform(get("/api/alerts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .param("unreadOnly", "true"))
                .andExpect(status().isOk());
    }

    @Test
    void getAlerts_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/alerts"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void markAlertAsRead_validOwner_returns200() throws Exception {
        UUID alertId = UUID.randomUUID();
        AlertResponse response = new AlertResponse(
                alertId,
                userId,
                UUID.randomUUID(),
                "50% of your FOOD budget reached",
                AlertType.THRESHOLD_50,
                LocalDateTime.now(),
                true
        );

        when(alertService.markAlertAsRead(eq(userId), eq(alertId)))
                .thenReturn(response);

        mockMvc.perform(patch("/api/alerts/{id}/read", alertId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(alertId.toString()))
                .andExpect(jsonPath("$.isRead").value(true));
    }

    @Test
    void markAlertAsRead_crossUserAccess_returns403() throws Exception {
        UUID alertId = UUID.randomUUID();

        when(alertService.markAlertAsRead(eq(userId), eq(alertId)))
                .thenThrow(new AccessDeniedException("User does not own alert with id: " + alertId));

        mockMvc.perform(patch("/api/alerts/{id}/read", alertId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void markAlertAsRead_notFound_returns404() throws Exception {
        UUID alertId = UUID.randomUUID();

        when(alertService.markAlertAsRead(eq(userId), eq(alertId)))
                .thenThrow(new ResourceNotFoundException("Alert not found with id: " + alertId));

        mockMvc.perform(patch("/api/alerts/{id}/read", alertId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
