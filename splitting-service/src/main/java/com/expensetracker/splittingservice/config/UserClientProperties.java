package com.expensetracker.splittingservice.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "services.user-service")
public record UserClientProperties(
        String url,
        Duration connectTimeout,
        Duration readTimeout
) {
}
