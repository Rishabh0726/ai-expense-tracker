package com.expensetracker.analyticsservice.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "services.expense-service")
public record ExpenseClientProperties(
        String url,
        Duration connectTimeout,
        Duration readTimeout
) {
    public ExpenseClientProperties {
        if (connectTimeout == null) {
            connectTimeout = Duration.ofMillis(2000);
        }
        if (readTimeout == null) {
            readTimeout = Duration.ofMillis(3000);
        }
    }
}
