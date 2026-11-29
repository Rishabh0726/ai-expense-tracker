package com.expensetracker.expenseservice.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expensetracker.expenseservice.dto.AlertEvaluationRequest;
import com.expensetracker.expenseservice.entity.ExpenseCategory;
import com.expensetracker.expenseservice.security.InternalServiceAuthFilter;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AlertServiceClientTest {

    private static final String BASE_URL = "http://alert-service:8085";
    private static final String SECRET = "test-internal-service-secret";

    private MockRestServiceServer mockServer;
    private AlertServiceClient alertServiceClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        mockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        alertServiceClient = new AlertServiceClient(
                restClient,
                SECRET,
                true,
                Duration.ofSeconds(2),
                Duration.ofSeconds(3)
        );
    }

    @Test
    void evaluateBudget_successfulCall_sendsExpectedHeadersAndPayload() {
        UUID userId = UUID.randomUUID();
        LocalDateTime evaluatedAt = LocalDateTime.of(2026, 11, 29, 10, 0);
        AlertEvaluationRequest request = new AlertEvaluationRequest(
                userId,
                ExpenseCategory.FOOD,
                "2026-11",
                new BigDecimal("2450.75"),
                evaluatedAt
        );

        mockServer.expect(requestTo(BASE_URL + "/internal/alerts/evaluate"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(InternalServiceAuthFilter.SERVICE_TOKEN_HEADER, SECRET))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.category").value("FOOD"))
                .andExpect(jsonPath("$.month").value("2026-11"))
                .andExpect(jsonPath("$.committedTotal").value(2450.75))
                .andRespond(withSuccess());

        assertThatCode(() -> alertServiceClient.evaluateBudget(request)).doesNotThrowAnyException();
        mockServer.verify();
    }

    @Test
    void evaluateBudget_serverError500_logsWarningAndDoesNotPropagateException() {
        AlertEvaluationRequest request = new AlertEvaluationRequest(
                UUID.randomUUID(),
                ExpenseCategory.TRANSPORT,
                "2026-11",
                new BigDecimal("500.00"),
                LocalDateTime.now()
        );

        mockServer.expect(requestTo(BASE_URL + "/internal/alerts/evaluate"))
                .andRespond(withServerError());

        assertThatCode(() -> alertServiceClient.evaluateBudget(request)).doesNotThrowAnyException();
        mockServer.verify();
    }

    @Test
    void evaluateBudget_clientError400_logsWarningAndDoesNotPropagateException() {
        AlertEvaluationRequest request = new AlertEvaluationRequest(
                UUID.randomUUID(),
                ExpenseCategory.SHOPPING,
                "2026-11",
                new BigDecimal("100.00"),
                LocalDateTime.now()
        );

        mockServer.expect(requestTo(BASE_URL + "/internal/alerts/evaluate"))
                .andRespond(withBadRequest());

        assertThatCode(() -> alertServiceClient.evaluateBudget(request)).doesNotThrowAnyException();
        mockServer.verify();
    }

    @Test
    void evaluateBudget_connectionFailure_logsWarningAndDoesNotPropagateException() {
        AlertEvaluationRequest request = new AlertEvaluationRequest(
                UUID.randomUUID(),
                ExpenseCategory.BILLS,
                "2026-11",
                new BigDecimal("350.00"),
                LocalDateTime.now()
        );

        mockServer.expect(requestTo(BASE_URL + "/internal/alerts/evaluate"))
                .andRespond(withException(new IOException("Connection refused")));

        assertThatCode(() -> alertServiceClient.evaluateBudget(request)).doesNotThrowAnyException();
        mockServer.verify();
    }

    @Test
    void evaluateBudget_disabledIntegration_performsNoOutgoingHttpRequest() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer localMockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        AlertServiceClient disabledClient = new AlertServiceClient(
                restClient,
                SECRET,
                false,
                Duration.ofSeconds(2),
                Duration.ofSeconds(3)
        );

        AlertEvaluationRequest request = new AlertEvaluationRequest(
                UUID.randomUUID(),
                ExpenseCategory.FOOD,
                "2026-11",
                new BigDecimal("150.00"),
                LocalDateTime.now()
        );

        assertThat(disabledClient.isEnabled()).isFalse();
        assertThatCode(() -> disabledClient.evaluateBudget(request)).doesNotThrowAnyException();
        localMockServer.verify(); // verifies no requests were executed
    }

    @Test
    void evaluateBudget_preservesExactBigDecimalAmountsIncludingZero() {
        UUID userId = UUID.randomUUID();
        AlertEvaluationRequest zeroRequest = new AlertEvaluationRequest(
                userId,
                ExpenseCategory.ENTERTAINMENT,
                "2026-11",
                BigDecimal.ZERO,
                LocalDateTime.now()
        );

        mockServer.expect(requestTo(BASE_URL + "/internal/alerts/evaluate"))
                .andExpect(jsonPath("$.committedTotal").value(0))
                .andRespond(withSuccess());

        alertServiceClient.evaluateBudget(zeroRequest);
        mockServer.verify();
    }

    @Test
    void clientConfiguration_boundedTimeoutsAreEnforcedAndDefaultDisabled() {
        AlertServiceClient defaultClient = new AlertServiceClient(BASE_URL, SECRET);
        assertThat(defaultClient.getConnectTimeout()).isEqualTo(Duration.ofSeconds(2));
        assertThat(defaultClient.getReadTimeout()).isEqualTo(Duration.ofSeconds(3));
        assertThat(defaultClient.isEnabled()).isFalse();

        AlertServiceClient explicitlyEnabledClient = new AlertServiceClient(BASE_URL, SECRET, true);
        assertThat(explicitlyEnabledClient.getConnectTimeout()).isEqualTo(Duration.ofSeconds(2));
        assertThat(explicitlyEnabledClient.getReadTimeout()).isEqualTo(Duration.ofSeconds(3));
        assertThat(explicitlyEnabledClient.isEnabled()).isTrue();
    }
}
