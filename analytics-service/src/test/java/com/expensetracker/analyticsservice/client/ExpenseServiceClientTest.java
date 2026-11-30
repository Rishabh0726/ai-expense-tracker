package com.expensetracker.analyticsservice.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expensetracker.analyticsservice.dto.DownstreamExpenseResponse;
import com.expensetracker.analyticsservice.dto.ExpenseCategory;
import com.expensetracker.analyticsservice.exception.BadGatewayException;
import com.expensetracker.analyticsservice.exception.InvalidRequestException;
import com.expensetracker.analyticsservice.exception.ServiceUnavailableException;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
    private static final String SECRET = "synthetic-service-secret-123";
    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final YearMonth TEST_MONTH = YearMonth.of(2026, 3);
    private static final String JWT_TOKEN = "synthetic.jwt.token";

    private MockRestServiceServer mockServer;
    private ExpenseServiceClient client;
    private Jwt jwt;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        mockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        client = ExpenseServiceClient.createForTesting(restClient, SECRET);

        jwt = Jwt.withTokenValue(JWT_TOKEN)
                .header("alg", "HS256")
                .subject(USER_ID.toString())
                .issuer("ai-expense-tracker")
                .audience(List.of("ai-expense-tracker-api"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
    }

    @Test
    @DisplayName("1. Correct endpoint path and month query parameter")
    void getUserExpensesForMonth_correctPathAndQueryParams() {
        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        List<DownstreamExpenseResponse> result = client.getUserExpensesForMonth(jwt, TEST_MONTH);
        assertThat(result).isEmpty();
        mockServer.verify();
    }

    @Test
    @DisplayName("2. Original JWT forwarding in Authorization Bearer header")
    void getUserExpensesForMonth_forwardsOriginalJwt() {
        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + JWT_TOKEN))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        client.getUserExpensesForMonth(jwt, TEST_MONTH);
        mockServer.verify();
    }

    @Test
    @DisplayName("3. Internal service token forwarding in X-Service-Token header")
    void getUserExpensesForMonth_forwardsInternalServiceToken() {
        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andExpect(header("X-Service-Token", SECRET))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        client.getUserExpensesForMonth(jwt, TEST_MONTH);
        mockServer.verify();
    }

    @Test
    @DisplayName("4. Successful typed expense response with unknown fields ignored")
    void getUserExpensesForMonth_successTypedResponseWithUnknownFieldsIgnored() {
        UUID expId = UUID.randomUUID();
        String json = """
                [
                  {
                    "id": "%s",
                    "userId": "%s",
                    "title": "Grocery Shopping",
                    "amount": 250.50,
                    "category": "FOOD",
                    "description": "Weekly essentials",
                    "expenseDate": "2026-03-15",
                    "createdAt": "2026-03-15T10:00:00",
                    "updatedAt": "2026-03-15T10:00:00",
                    "extraUnknownField": "should not break deserialization",
                    "futureMetadata": {"version": 2}
                  }
                ]
                """.formatted(expId, USER_ID);

        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        List<DownstreamExpenseResponse> result = client.getUserExpensesForMonth(jwt, TEST_MONTH);
        assertThat(result).hasSize(1);
        DownstreamExpenseResponse exp = result.get(0);
        assertThat(exp.id()).isEqualTo(expId);
        assertThat(exp.userId()).isEqualTo(USER_ID);
        assertThat(exp.category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(exp.expenseDate()).isEqualTo(LocalDate.of(2026, 3, 15));
        mockServer.verify();
    }

    @Test
    @DisplayName("5. Exact decimal monetary values preserved as BigDecimal")
    void getUserExpensesForMonth_exactDecimalMonetaryValue() {
        UUID expId = UUID.randomUUID();
        String json = """
                [
                  {
                    "id": "%s",
                    "userId": "%s",
                    "title": "Precision Test",
                    "amount": 12345.67,
                    "category": "SHOPPING",
                    "expenseDate": "2026-03-01"
                  }
                ]
                """.formatted(expId, USER_ID);

        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        List<DownstreamExpenseResponse> result = client.getUserExpensesForMonth(jwt, TEST_MONTH);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).amount()).isEqualByComparingTo(new BigDecimal("12345.67"));
        mockServer.verify();
    }

    @Test
    @DisplayName("6. Valid empty JSON array returned as empty list")
    void getUserExpensesForMonth_validEmptyJsonArray() {
        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        List<DownstreamExpenseResponse> result = client.getUserExpensesForMonth(jwt, TEST_MONTH);
        assertThat(result).isNotNull().isEmpty();
        mockServer.verify();
    }

    @Test
    @DisplayName("7. Missing or null response body throws BadGatewayException")
    void getUserExpensesForMonth_nullResponseBody_throwsBadGateway() {
        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("null body");
        mockServer.verify();
    }

    @Test
    @DisplayName("8. Malformed response JSON throws BadGatewayException")
    void getUserExpensesForMonth_malformedJson_throwsBadGateway() {
        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withSuccess("{not a valid json", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("downstream Expense Service");
        mockServer.verify();
    }

    @Test
    @DisplayName("9. Missing required response fields throws BadGatewayException")
    void getUserExpensesForMonth_missingRequiredFields_throwsBadGateway() {
        String jsonMissingId = """
                [
                  {
                    "userId": "%s",
                    "amount": 100.00,
                    "category": "FOOD",
                    "expenseDate": "2026-03-10"
                  }
                ]
                """.formatted(USER_ID);

        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withSuccess(jsonMissingId, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("null id");
        mockServer.verify();
    }

    @Test
    @DisplayName("10. Invalid amount (zero or negative) throws BadGatewayException")
    void getUserExpensesForMonth_invalidAmount_throwsBadGateway() {
        String jsonZeroAmount = """
                [
                  {
                    "id": "%s",
                    "userId": "%s",
                    "amount": 0.00,
                    "category": "FOOD",
                    "expenseDate": "2026-03-10"
                  }
                ]
                """.formatted(UUID.randomUUID(), USER_ID);

        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withSuccess(jsonZeroAmount, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("non-positive amount");
        mockServer.verify();
    }

    @Test
    @DisplayName("10b. Amount exceeding DECIMAL(12,2) limit throws BadGatewayException")
    void getUserExpensesForMonth_amountExceedingLimit_throwsBadGateway() {
        String jsonExcessAmount = """
                [
                  {
                    "id": "%s",
                    "userId": "%s",
                    "amount": 10000000000.00,
                    "category": "FOOD",
                    "expenseDate": "2026-03-10"
                  }
                ]
                """.formatted(UUID.randomUUID(), USER_ID);

        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withSuccess(jsonExcessAmount, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("exceeds DECIMAL(12,2) limit");
        mockServer.verify();
    }

    @Test
    @DisplayName("11. Unexpected expense owner (ownership mismatch) throws BadGatewayException")
    void getUserExpensesForMonth_ownershipMismatch_throwsBadGateway() {
        UUID otherUserId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        String jsonOtherOwner = """
                [
                  {
                    "id": "%s",
                    "userId": "%s",
                    "amount": 50.00,
                    "category": "TRANSPORT",
                    "expenseDate": "2026-03-10"
                  }
                ]
                """.formatted(UUID.randomUUID(), otherUserId);

        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withSuccess(jsonOtherOwner, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("ownership mismatch");
        mockServer.verify();
    }

    @Test
    @DisplayName("11b. Duplicate expense IDs in response throws BadGatewayException")
    void getUserExpensesForMonth_duplicateExpenseIds_throwsBadGateway() {
        UUID duplicateId = UUID.randomUUID();
        String jsonDuplicates = """
                [
                  {
                    "id": "%s",
                    "userId": "%s",
                    "amount": 50.00,
                    "category": "FOOD",
                    "expenseDate": "2026-03-10"
                  },
                  {
                    "id": "%s",
                    "userId": "%s",
                    "amount": 60.00,
                    "category": "TRANSPORT",
                    "expenseDate": "2026-03-12"
                  }
                ]
                """.formatted(duplicateId, USER_ID, duplicateId, USER_ID);

        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withSuccess(jsonDuplicates, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("Duplicate expense id detected");
        mockServer.verify();
    }

    @Test
    @DisplayName("12. Expense date outside requested month throws BadGatewayException")
    void getUserExpensesForMonth_dateOutsideMonth_throwsBadGateway() {
        String jsonOutsideMonth = """
                [
                  {
                    "id": "%s",
                    "userId": "%s",
                    "amount": 75.00,
                    "category": "BILLS",
                    "expenseDate": "2026-04-02"
                  }
                ]
                """.formatted(UUID.randomUUID(), USER_ID);

        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withSuccess(jsonOutsideMonth, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("outside requested month");
        mockServer.verify();
    }

    @Test
    @DisplayName("13. Downstream HTTP 401 or 403 throws BadGatewayException")
    void getUserExpensesForMonth_downstream401or403_throwsBadGateway() {
        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("client error status 403");
        mockServer.verify();
    }

    @Test
    @DisplayName("14. Downstream HTTP 400 throws BadGatewayException")
    void getUserExpensesForMonth_downstream400_throwsBadGateway() {
        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withBadRequest());

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("client error status 400");
        mockServer.verify();
    }

    @Test
    @DisplayName("15. Downstream HTTP 500 or 503 throws ServiceUnavailableException")
    void getUserExpensesForMonth_downstream500_throwsServiceUnavailable() {
        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("Downstream Expense Service unavailable with status 500");
        mockServer.verify();
    }

    @Test
    @DisplayName("16. Simulated connection failure throws ServiceUnavailableException")
    void getUserExpensesForMonth_connectionFailure_throwsServiceUnavailable() {
        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withException(new IOException("Connection refused")));

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("network failure");
        mockServer.verify();
    }

    @Test
    @DisplayName("17. Simulated read timeout throws ServiceUnavailableException")
    void getUserExpensesForMonth_readTimeout_throwsServiceUnavailable() {
        mockServer.expect(requestTo("http://expense-service:8082/internal/expenses/user?month=2026-03"))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, TEST_MONTH))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("network failure");
        mockServer.verify();
    }

    @Test
    @DisplayName("18. Rejection of missing or invalid client inputs (null jwt, blank token, null month, invalid UUID subject)")
    void getUserExpensesForMonth_invalidClientInputs_throwsInvalidRequestException() {
        assertThatThrownBy(() -> client.getUserExpensesForMonth(null, TEST_MONTH))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Authenticated JWT is required");

        Jwt blankTokenJwt = mock(Jwt.class);
        when(blankTokenJwt.getTokenValue()).thenReturn("   ");
        assertThatThrownBy(() -> client.getUserExpensesForMonth(blankTokenJwt, TEST_MONTH))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("must not be blank");

        assertThatThrownBy(() -> client.getUserExpensesForMonth(jwt, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Month is required");

        Jwt nonUuidSubjectJwt = Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .subject("not-a-uuid")
                .build();
        assertThatThrownBy(() -> client.getUserExpensesForMonth(nonUuidSubjectJwt, TEST_MONTH))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("JWT subject must be a valid UUID");
    }
}
