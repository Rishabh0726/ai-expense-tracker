package com.expensetracker.splittingservice.client;

import com.expensetracker.splittingservice.config.UserClientProperties;
import com.expensetracker.splittingservice.exception.BadGatewayException;
import com.expensetracker.splittingservice.exception.InvalidRequestException;
import com.expensetracker.splittingservice.exception.ResourceNotFoundException;
import com.expensetracker.splittingservice.exception.ServiceUnavailableException;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class UserServiceClient {

    private static final Logger log = LoggerFactory.getLogger(UserServiceClient.class);
    private static final int MAX_FULL_NAME_LENGTH = 100;

    private final RestClient restClient;
    private final Duration connectTimeout;
    private final Duration readTimeout;

    @Autowired
    public UserServiceClient(@Qualifier("userRestClient") RestClient userRestClient, UserClientProperties properties) {
        this(
                userRestClient,
                properties != null && properties.connectTimeout() != null
                        ? properties.connectTimeout()
                        : Duration.ofSeconds(2),
                properties != null && properties.readTimeout() != null
                        ? properties.readTimeout()
                        : Duration.ofSeconds(3)
        );
    }

    public UserServiceClient(
            RestClient restClient,
            Duration connectTimeout,
            Duration readTimeout) {
        this.restClient = restClient;
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public PublicUserResponse getUserById(UUID userId, Jwt jwt) {
        if (userId == null) {
            throw new InvalidRequestException("User ID is required");
        }
        if (jwt == null || jwt.getTokenValue() == null || jwt.getTokenValue().isBlank()) {
            throw new InvalidRequestException("Authenticated JWT is required");
        }

        PublicUserResponse response;
        try {
            response = restClient.get()
                    .uri("/api/users/{id}", userId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt.getTokenValue())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .onStatus(status -> status.value() == HttpStatus.NOT_FOUND.value(), (req, res) -> {
                        log.warn("Downstream User Service reported user not found: userId={}", userId);
                        throw new ResourceNotFoundException("User not found with id: " + userId);
                    })
                    .onStatus(HttpStatusCode::is4xxClientError, (req, res) -> {
                        int code = res.getStatusCode().value();
                        log.warn("Downstream User Service returned client error status={} for userId={}", code, userId);
                        throw new BadGatewayException("Downstream User Service returned client error status " + code);
                    })
                    .onStatus(HttpStatusCode::is5xxServerError, (req, res) -> {
                        int code = res.getStatusCode().value();
                        log.warn("Downstream User Service returned server error status={} for userId={}", code, userId);
                        throw new ServiceUnavailableException("Downstream User Service unavailable with status " + code);
                    })
                    .body(PublicUserResponse.class);
        } catch (ResourceNotFoundException | BadGatewayException | ServiceUnavailableException ex) {
            throw ex;
        } catch (ResourceAccessException ex) {
            log.warn("Downstream User Service network or timeout error for userId={}, exception={}", userId, ex.getClass().getSimpleName());
            throw new ServiceUnavailableException("Downstream User Service network failure or timeout", ex);
        } catch (RestClientException ex) {
            if (isNetworkOrTimeout(ex)) {
                log.warn("Downstream User Service nested network or timeout error for userId={}, exception={}", userId, ex.getClass().getSimpleName());
                throw new ServiceUnavailableException("Downstream User Service network failure or timeout", ex);
            }
            log.warn("Downstream User Service REST client error for userId={}, exception={}", userId, ex.getClass().getSimpleName());
            throw new BadGatewayException("Invalid or malformed response from downstream User Service", ex);
        } catch (Exception ex) {
            if (isNetworkOrTimeout(ex)) {
                log.warn("Downstream User Service nested network or timeout error for userId={}, exception={}", userId, ex.getClass().getSimpleName());
                throw new ServiceUnavailableException("Downstream User Service network failure or timeout", ex);
            }
            log.error("Unexpected error communicating with downstream User Service for userId={}, exception={}", userId, ex.getClass().getSimpleName());
            throw new BadGatewayException("Unexpected error communicating with downstream User Service", ex);
        }

        if (response == null) {
            log.warn("Downstream User Service returned null response body for userId={}", userId);
            throw new BadGatewayException("Downstream User Service returned null body");
        }

        validateUserResponse(response, userId);

        return response;
    }

    private boolean isNetworkOrTimeout(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof ResourceAccessException
                    || current instanceof java.net.SocketTimeoutException
                    || current instanceof java.net.ConnectException
                    || current instanceof java.net.http.HttpConnectTimeoutException
                    || current instanceof java.net.http.HttpTimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private void validateUserResponse(PublicUserResponse response, UUID requestedUserId) {
        if (response.id() == null) {
            throw new BadGatewayException("Downstream User Service response contains null id");
        }
        if (!requestedUserId.equals(response.id())) {
            log.warn("Downstream User Service returned mismatched user ID: requested={}, received={}",
                    requestedUserId, response.id());
            throw new BadGatewayException("Downstream User Service returned mismatched user ID");
        }
        if (response.fullName() == null || response.fullName().isBlank()) {
            throw new BadGatewayException("Downstream User Service response contains missing or blank full name");
        }
        if (response.fullName().length() > MAX_FULL_NAME_LENGTH) {
            throw new BadGatewayException("Downstream User Service full name exceeds maximum allowed length of " + MAX_FULL_NAME_LENGTH);
        }
    }
}
