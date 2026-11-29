package com.expensetracker.expenseservice.client;

import com.expensetracker.expenseservice.dto.AlertEvaluationRequest;
import com.expensetracker.expenseservice.security.InternalServiceAuthFilter;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class AlertServiceClient {

    private static final Logger log = LoggerFactory.getLogger(AlertServiceClient.class);

    private final RestClient restClient;
    private final String internalServiceSecret;
    private final boolean enabled;
    private final Duration connectTimeout;
    private final Duration readTimeout;

    @Autowired
    public AlertServiceClient(
            @Value("${services.alert-service.url}") String alertServiceUrl,
            @Value("${internal.service-secret}") String internalServiceSecret,
            @Value("${services.alert-service.enabled:false}") boolean enabled) {
        this(
                buildRestClient(alertServiceUrl, Duration.ofSeconds(2), Duration.ofSeconds(3)),
                internalServiceSecret,
                enabled,
                Duration.ofSeconds(2),
                Duration.ofSeconds(3)
        );
    }

    public AlertServiceClient(
            String alertServiceUrl,
            String internalServiceSecret) {
        this(alertServiceUrl, internalServiceSecret, false);
    }

    AlertServiceClient(
            RestClient restClient,
            String internalServiceSecret,
            boolean enabled,
            Duration connectTimeout,
            Duration readTimeout) {
        this.restClient = restClient;
        this.internalServiceSecret = internalServiceSecret;
        this.enabled = enabled;
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
    }

    private static RestClient buildRestClient(String alertServiceUrl, Duration connectTimeout, Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .baseUrl(alertServiceUrl)
                .requestFactory(factory)
                .build();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public void evaluateBudget(AlertEvaluationRequest request) {
        if (!enabled) {
            log.debug("Alert evaluation skipped: alert service integration is disabled");
            return;
        }
        try {
            restClient.post()
                    .uri("/internal/alerts/evaluate")
                    .header(InternalServiceAuthFilter.SERVICE_TOKEN_HEADER, internalServiceSecret)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            log.warn("Alert evaluation call failed for userId={}, category={}, month={}: {}",
                    request.userId(), request.category(), request.month(), ex.getMessage());
        } catch (Exception ex) {
            log.warn("Unexpected failure during alert evaluation for userId={}, category={}, month={}: {}",
                    request.userId(), request.category(), request.month(), ex.getMessage());
        }
    }
}
