package com.expensetracker.alertservice.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expensetracker.alertservice.dto.CategoryTotalResponse;
import com.expensetracker.alertservice.entity.ExpenseCategory;
import com.expensetracker.alertservice.exception.BadGatewayException;
import com.expensetracker.alertservice.exception.InvalidRequestException;
import com.expensetracker.alertservice.exception.ServiceUnavailableException;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class ExpenseServiceClientTest {

    private static final String BASE_URL = "http://expense-service:8082";
    private static final String SERVICE_SECRET = "test-internal-secret-12345678901234567890";

    private MockRestServiceServer server;
    private ExpenseServiceClient client;
    private Jwt jwt;
    private UUID userId;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        client = new ExpenseServiceClient(
                restClient,
                SERVICE_SECRET,
                Duration.ofSeconds(2),
                Duration.ofSeconds(3)
        );

        userId = UUID.randomUUID();
        jwt = new Jwt(
                "mock.jwt.token",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "HS256"),
                Map.of("sub", userId.toString(), "iss", "ai-expense-tracker")
        );
    }

    @Test
    void getCategoryTotal_success_returnsValidResponse() {
        String expectedUrl = BASE_URL + "/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + userId;
        String json = String.format("""
                {
                  "userId": "%s",
                  "category": "FOOD",
                  "month": "2026-11",
                  "totalSpent": 1500.50,
                  "evaluatedAt": "2026-11-20T10:15:30"
                }
                """, userId);

        server.expect(requestTo(expectedUrl))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer mock.jwt.token"))
                .andExpect(header("X-Service-Token", SERVICE_SECRET))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        CategoryTotalResponse response = client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt);

        assertThat(response).isNotNull();
        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(response.month()).isEqualTo("2026-11");
        assertThat(response.totalSpent()).isEqualByComparingTo("1500.50");
        assertThat(response.evaluatedAt()).isNotNull();
        server.verify();
    }

    @Test
    void getCategoryTotal_nullUserId_throwsInvalidRequestException() {
        assertThatThrownBy(() -> client.getCategoryTotal(null, ExpenseCategory.FOOD, "2026-11", jwt))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("User ID is required");
    }

    @Test
    void getCategoryTotal_nullCategory_throwsInvalidRequestException() {
        assertThatThrownBy(() -> client.getCategoryTotal(userId, null, "2026-11", jwt))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Category is required");
    }

    @Test
    void getCategoryTotal_nullOrBlankMonth_throwsInvalidRequestException() {
        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "", jwt))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Month is required");
    }

    @Test
    void getCategoryTotal_nullJwt_throwsInvalidRequestException() {
        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Authenticated JWT is required");
    }

    @Test
    void getCategoryTotal_downstream4xx_throwsBadGatewayException() {
        String expectedUrl = BASE_URL + "/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + userId;

        server.expect(requestTo(expectedUrl))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("status 403");
        server.verify();
    }

    @Test
    void getCategoryTotal_downstream5xx_throwsServiceUnavailableException() {
        String expectedUrl = BASE_URL + "/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + userId;

        server.expect(requestTo(expectedUrl))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("status 500");
        server.verify();
    }

    @Test
    void getCategoryTotal_connectException_throwsServiceUnavailableException() {
        String expectedUrl = BASE_URL + "/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + userId;

        server.expect(requestTo(expectedUrl))
                .andRespond(withException(new ConnectException("Connection refused")));

        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("network failure or timeout");
        server.verify();
    }

    @Test
    void getCategoryTotal_socketTimeoutException_throwsServiceUnavailableException() {
        String expectedUrl = BASE_URL + "/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + userId;

        server.expect(requestTo(expectedUrl))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));

        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("network failure or timeout");
        server.verify();
    }

    @Test
    void getCategoryTotal_nullBody_throwsBadGatewayException() {
        String expectedUrl = BASE_URL + "/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + userId;

        server.expect(requestTo(expectedUrl))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("null body");
        server.verify();
    }

    @Test
    void getCategoryTotal_negativeTotalSpent_throwsBadGatewayException() {
        String expectedUrl = BASE_URL + "/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + userId;
        String json = String.format("""
                {
                  "userId": "%s",
                  "category": "FOOD",
                  "month": "2026-11",
                  "totalSpent": -10.00
                }
                """, userId);

        server.expect(requestTo(expectedUrl))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("invalid totalSpent");
        server.verify();
    }

    @Test
    void getCategoryTotal_mismatchedUserId_throwsBadGatewayException() {
        String expectedUrl = BASE_URL + "/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + userId;
        String json = String.format("""
                {
                  "userId": "%s",
                  "category": "FOOD",
                  "month": "2026-11",
                  "totalSpent": 100.00,
                  "evaluatedAt": "2026-11-20T10:00:00"
                }
                """, UUID.randomUUID());

        server.expect(requestTo(expectedUrl))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("mismatched user ID");
        server.verify();
    }

    @Test
    void getCategoryTotal_mismatchedCategory_throwsBadGatewayException() {
        String expectedUrl = BASE_URL + "/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + userId;
        String json = String.format("""
                {
                  "userId": "%s",
                  "category": "TRAVEL",
                  "month": "2026-11",
                  "totalSpent": 100.00,
                  "evaluatedAt": "2026-11-20T10:00:00"
                }
                """, userId);

        server.expect(requestTo(expectedUrl))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("mismatched category");
        server.verify();
    }

    @Test
    void getCategoryTotal_mismatchedMonth_throwsBadGatewayException() {
        String expectedUrl = BASE_URL + "/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + userId;
        String json = String.format("""
                {
                  "userId": "%s",
                  "category": "FOOD",
                  "month": "2026-12",
                  "totalSpent": 100.00,
                  "evaluatedAt": "2026-11-20T10:00:00"
                }
                """, userId);

        server.expect(requestTo(expectedUrl))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("mismatched month");
        server.verify();
    }

    @Test
    void getCategoryTotal_nullEvaluatedAt_throwsBadGatewayException() {
        String expectedUrl = BASE_URL + "/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + userId;
        String json = String.format("""
                {
                  "userId": "%s",
                  "category": "FOOD",
                  "month": "2026-11",
                  "totalSpent": 100.00,
                  "evaluatedAt": null
                }
                """, userId);

        server.expect(requestTo(expectedUrl))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("null evaluatedAt");
        server.verify();
    }

    @Test
    void getCategoryTotal_invalidMonetaryPrecision_throwsBadGatewayException() {
        String expectedUrl = BASE_URL + "/internal/expenses/category-total?category=FOOD&month=2026-11&userId=" + userId;
        String json = String.format("""
                {
                  "userId": "%s",
                  "category": "FOOD",
                  "month": "2026-11",
                  "totalSpent": 100.555,
                  "evaluatedAt": "2026-11-20T10:00:00"
                }
                """, userId);

        server.expect(requestTo(expectedUrl))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getCategoryTotal(userId, ExpenseCategory.FOOD, "2026-11", jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("invalid totalSpent precision");
        server.verify();
    }
}
