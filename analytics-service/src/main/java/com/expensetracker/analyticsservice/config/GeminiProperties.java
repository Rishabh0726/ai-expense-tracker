package com.expensetracker.analyticsservice.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "gemini")
public record GeminiProperties(
        String apiUrl,
        String model,
        String apiKey,
        Duration connectTimeout,
        Duration readTimeout
) {
    public GeminiProperties {
        if (apiUrl == null || apiUrl.isBlank()) {
            apiUrl = "https://generativelanguage.googleapis.com";
        }
        if (model == null || model.isBlank()) {
            model = "gemini-3.8-flash";
        }
        if (connectTimeout == null) {
            connectTimeout = Duration.ofMillis(3000);
        }
        if (readTimeout == null) {
            readTimeout = Duration.ofMillis(20000);
        }
    }

    public boolean hasValidApiKey() {
        if (apiKey == null || apiKey.isBlank()) {
            return false;
        }
        String trimmed = apiKey.trim();
        return !trimmed.equalsIgnoreCase("your_gemini_api_key_here")
                && !trimmed.equalsIgnoreCase("change_me_your_gemini_api_key")
                && !trimmed.equalsIgnoreCase("placeholder")
                && !trimmed.equalsIgnoreCase("test");
    }
}
