package com.expensetracker.analyticsservice.client;

import com.expensetracker.analyticsservice.config.ExpenseClientProperties;
import com.expensetracker.analyticsservice.dto.DownstreamExpenseResponse;
import com.expensetracker.analyticsservice.exception.BadGatewayException;
import com.expensetracker.analyticsservice.exception.InvalidRequestException;
import com.expensetracker.analyticsservice.exception.ServiceUnavailableException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class ExpenseServiceClient {

    private static final Logger log = LoggerFactory.getLogger(ExpenseServiceClient.class);
    private static final String SERVICE_TOKEN_HEADER = "X-Service-Token";
    private static final BigDecimal MAX_DECIMAL_12_2 = new BigDecimal("9999999999.99");

    private final RestClient restClient;
    private final String internalServiceSecret;
    private final Duration connectTimeout;
    private final Duration readTimeout;

    @Autowired
    public ExpenseServiceClient(
            RestClient expenseRestClient,
            ExpenseClientProperties properties,
            @Value("${internal.service-secret}") String internalServiceSecret) {
        this(
                expenseRestClient,
                internalServiceSecret,
                properties != null && properties.connectTimeout() != null
                        ? properties.connectTimeout()
                        : Duration.ofMillis(2000),
                properties != null && properties.readTimeout() != null
                        ? properties.readTimeout()
                        : Duration.ofMillis(3000)
        );
    }

    ExpenseServiceClient(
            RestClient restClient,
            String internalServiceSecret,
            Duration connectTimeout,
            Duration readTimeout) {
        this.restClient = restClient;
        this.internalServiceSecret = internalServiceSecret;
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
    }

    public static ExpenseServiceClient createForTesting(
            RestClient restClient,
            String internalServiceSecret) {
        return new ExpenseServiceClient(
                restClient,
                internalServiceSecret,
                Duration.ofMillis(2000),
                Duration.ofMillis(3000)
        );
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public List<DownstreamExpenseResponse> getUserExpensesForMonth(Jwt jwt, YearMonth month) {
        if (jwt == null) {
            throw new InvalidRequestException("Authenticated JWT is required");
        }
        if (jwt.getTokenValue() == null || jwt.getTokenValue().isBlank()) {
            throw new InvalidRequestException("Authenticated JWT token value must not be blank");
        }
        if (month == null) {
            throw new InvalidRequestException("Month is required");
        }

        UUID expectedUserId;
        try {
            expectedUserId = UUID.fromString(jwt.getSubject());
        } catch (Exception ex) {
            throw new InvalidRequestException("JWT subject must be a valid UUID");
        }

        String monthParam = month.toString();

        List<DownstreamExpenseResponse> expenses;
        try {
            expenses = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/internal/expenses/user")
                            .queryParam("month", monthParam)
                            .build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt.getTokenValue())
                    .header(SERVICE_TOKEN_HEADER, internalServiceSecret != null ? internalServiceSecret : "")
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
                        int code = response.getStatusCode().value();
                        log.warn("Downstream Expense Service returned client error status={}", code);
                        throw new BadGatewayException("Downstream Expense Service returned client error status " + code);
                    })
                    .onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
                        int code = response.getStatusCode().value();
                        log.warn("Downstream Expense Service returned server error status={}", code);
                        throw new ServiceUnavailableException("Downstream Expense Service unavailable with status " + code);
                    })
                    .body(new ParameterizedTypeReference<List<DownstreamExpenseResponse>>() {});
        } catch (BadGatewayException | ServiceUnavailableException ex) {
            throw ex;
        } catch (ResourceAccessException ex) {
            log.warn("Downstream Expense Service network access error: {}", ex.getMessage());
            throw new ServiceUnavailableException("Downstream Expense Service network failure", ex);
        } catch (RestClientException ex) {
            log.warn("Downstream Expense Service REST client error: {}", ex.getMessage());
            throw new BadGatewayException("Invalid or malformed response from downstream Expense Service", ex);
        } catch (Exception ex) {
            log.error("Unexpected error calling downstream Expense Service", ex);
            throw new BadGatewayException("Unexpected error communicating with downstream Expense Service", ex);
        }

        if (expenses == null) {
            log.warn("Downstream Expense Service returned null body for user={}", expectedUserId);
            throw new BadGatewayException("Downstream Expense Service returned null body");
        }

        validateExpenses(expenses, expectedUserId, month);

        return expenses;
    }

    private void validateExpenses(List<DownstreamExpenseResponse> expenses, UUID expectedUserId, YearMonth requestedMonth) {
        Set<UUID> seenIds = new HashSet<>();
        for (int i = 0; i < expenses.size(); i++) {
            DownstreamExpenseResponse exp = expenses.get(i);
            if (exp == null) {
                throw new BadGatewayException("Expense record at index " + i + " is null");
            }
            if (exp.id() == null) {
                throw new BadGatewayException("Expense record at index " + i + " has null id");
            }
            if (!seenIds.add(exp.id())) {
                log.warn("Duplicate expense ID detected at index {}: id={}", i, exp.id());
                throw new BadGatewayException("Duplicate expense id detected: " + exp.id());
            }
            if (exp.userId() == null) {
                throw new BadGatewayException("Expense record at index " + i + " has null userId");
            }
            if (!expectedUserId.equals(exp.userId())) {
                log.warn("Ownership mismatch at index {}: expected user={}, received user={}", i, expectedUserId, exp.userId());
                throw new BadGatewayException("Expense record ownership mismatch");
            }
            if (exp.amount() == null) {
                throw new BadGatewayException("Expense record at index " + i + " has null amount");
            }
            if (exp.amount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BadGatewayException("Expense record at index " + i + " has non-positive amount: " + exp.amount());
            }
            if (exp.amount().scale() > 2) {
                throw new BadGatewayException("Expense record at index " + i + " has amount with scale > 2: " + exp.amount());
            }
            if (exp.amount().compareTo(MAX_DECIMAL_12_2) > 0) {
                throw new BadGatewayException("Expense record at index " + i + " exceeds DECIMAL(12,2) limit: " + exp.amount());
            }
            if (exp.category() == null) {
                throw new BadGatewayException("Expense record at index " + i + " has null category");
            }
            if (exp.expenseDate() == null) {
                throw new BadGatewayException("Expense record at index " + i + " has null expenseDate");
            }
            YearMonth expenseMonth = YearMonth.from(exp.expenseDate());
            if (!requestedMonth.equals(expenseMonth)) {
                log.warn("Expense date mismatch at index {}: requested month={}, expense date={}", i, requestedMonth, exp.expenseDate());
                throw new BadGatewayException("Expense record date " + exp.expenseDate() + " outside requested month " + requestedMonth);
            }
        }
    }
}
