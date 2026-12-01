package com.expensetracker.alertservice.client;

import com.expensetracker.alertservice.dto.CategoryTotalResponse;
import com.expensetracker.alertservice.entity.ExpenseCategory;
import com.expensetracker.alertservice.exception.BadGatewayException;
import com.expensetracker.alertservice.exception.InvalidRequestException;
import com.expensetracker.alertservice.exception.ServiceUnavailableException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class ExpenseServiceClient {

    private static final Logger log = LoggerFactory.getLogger(ExpenseServiceClient.class);
    private static final String SERVICE_TOKEN_HEADER = "X-Service-Token";

    private final RestClient restClient;
    private final String internalServiceSecret;
    private final Duration connectTimeout;
    private final Duration readTimeout;

    @Autowired
    public ExpenseServiceClient(
            @Qualifier("expenseRestClient") RestClient restClient,
            @Value("${internal.service-secret}") String internalServiceSecret,
            @Value("${services.expense-service.connect-timeout:2s}") Duration connectTimeout,
            @Value("${services.expense-service.read-timeout:3s}") Duration readTimeout) {
        this.restClient = restClient;
        this.internalServiceSecret = internalServiceSecret;
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public CategoryTotalResponse getCategoryTotal(UUID userId, ExpenseCategory category, String month, Jwt jwt) {
        if (userId == null) {
            throw new InvalidRequestException("User ID is required");
        }
        if (category == null) {
            throw new InvalidRequestException("Category is required");
        }
        if (month == null || month.isBlank()) {
            throw new InvalidRequestException("Month is required");
        }
        if (jwt == null || jwt.getTokenValue() == null || jwt.getTokenValue().isBlank()) {
            throw new InvalidRequestException("Authenticated JWT is required");
        }

        CategoryTotalResponse response;
        try {
            response = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/internal/expenses/category-total")
                            .queryParam("category", category.name())
                            .queryParam("month", month)
                            .queryParam("userId", userId)
                            .build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt.getTokenValue())
                    .header(SERVICE_TOKEN_HEADER, internalServiceSecret)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, (req, res) -> {
                        int code = res.getStatusCode().value();
                        log.warn("Downstream Expense Service returned client error status={} for userId={}, category={}, month={}",
                                code, userId, category, month);
                        throw new BadGatewayException("Downstream Expense Service returned client error status " + code);
                    })
                    .onStatus(HttpStatusCode::is5xxServerError, (req, res) -> {
                        int code = res.getStatusCode().value();
                        log.warn("Downstream Expense Service returned server error status={} for userId={}, category={}, month={}",
                                code, userId, category, month);
                        throw new ServiceUnavailableException("Downstream Expense Service unavailable with status " + code);
                    })
                    .body(CategoryTotalResponse.class);
        } catch (BadGatewayException | ServiceUnavailableException ex) {
            throw ex;
        } catch (ResourceAccessException ex) {
            log.warn("Downstream Expense Service network or timeout error for userId={}, category={}, month={}, exception={}",
                    userId, category, month, ex.getClass().getSimpleName());
            throw new ServiceUnavailableException("Downstream Expense Service network failure or timeout", ex);
        } catch (RestClientException ex) {
            if (isNetworkOrTimeout(ex)) {
                log.warn("Downstream Expense Service nested network or timeout error for userId={}, category={}, month={}, exception={}",
                        userId, category, month, ex.getClass().getSimpleName());
                throw new ServiceUnavailableException("Downstream Expense Service network failure or timeout", ex);
            }
            log.warn("Downstream Expense Service REST client error for userId={}, category={}, month={}, exception={}",
                    userId, category, month, ex.getClass().getSimpleName());
            throw new BadGatewayException("Invalid or malformed response from downstream Expense Service", ex);
        } catch (Exception ex) {
            if (isNetworkOrTimeout(ex)) {
                log.warn("Downstream Expense Service nested network or timeout error for userId={}, category={}, month={}, exception={}",
                        userId, category, month, ex.getClass().getSimpleName());
                throw new ServiceUnavailableException("Downstream Expense Service network failure or timeout", ex);
            }
            log.warn("Downstream Expense Service unexpected error for userId={}, category={}, month={}, exception={}",
                    userId, category, month, ex.getClass().getSimpleName());
            throw new BadGatewayException("Unexpected error communicating with downstream Expense Service", ex);
        }

        if (response == null) {
            log.warn("Downstream Expense Service returned null body for userId={}, category={}, month={}", userId, category, month);
            throw new BadGatewayException("Downstream Expense Service returned null body");
        }

        if (response.userId() != null && !response.userId().equals(userId)) {
            log.warn("Downstream Expense Service returned mismatched userId={} expected={}", response.userId(), userId);
            throw new BadGatewayException("Downstream Expense Service returned mismatched user ID");
        }

        if (response.category() != null && response.category() != category) {
            log.warn("Downstream Expense Service returned mismatched category={} expected={}", response.category(), category);
            throw new BadGatewayException("Downstream Expense Service returned mismatched category");
        }

        if (response.month() != null && !response.month().equals(month)) {
            log.warn("Downstream Expense Service returned mismatched month={} expected={}", response.month(), month);
            throw new BadGatewayException("Downstream Expense Service returned mismatched month");
        }

        if (response.totalSpent() == null || response.totalSpent().compareTo(java.math.BigDecimal.ZERO) < 0 || response.totalSpent().scale() > 2) {
            log.warn("Downstream Expense Service returned invalid totalSpent for userId={}, category={}, month={}", userId, category, month);
            throw new BadGatewayException("Downstream Expense Service returned invalid totalSpent precision or amount");
        }

        if (response.evaluatedAt() == null) {
            log.warn("Downstream Expense Service returned null evaluatedAt for userId={}, category={}, month={}", userId, category, month);
            throw new BadGatewayException("Downstream Expense Service returned null evaluatedAt");
        }

        return response;
    }

    private boolean isNetworkOrTimeout(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof SocketTimeoutException
                    || current instanceof ConnectException
                    || current instanceof ResourceAccessException
                    || current instanceof TimeoutException
                    || current instanceof IOException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    @Configuration
    public static class ClientConfig {

        @Bean("expenseRestClient")
        public RestClient expenseRestClient(
                @Value("${services.expense-service.url}") String expenseServiceUrl,
                @Value("${services.expense-service.connect-timeout:2s}") Duration connectTimeout,
                @Value("${services.expense-service.read-timeout:3s}") Duration readTimeout) {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout((int) connectTimeout.toMillis());
            factory.setReadTimeout((int) readTimeout.toMillis());

            return RestClient.builder()
                    .baseUrl(expenseServiceUrl)
                    .requestFactory(factory)
                    .build();
        }
    }
}
