package com.expensetracker.analyticsservice.config;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(GeminiProperties.class)
public class GeminiClientConfig {

    @Bean
    @Qualifier("geminiRestClient")
    public RestClient geminiRestClient(GeminiProperties properties) {
        String baseUrl = properties.apiUrl() != null && !properties.apiUrl().isBlank()
                ? properties.apiUrl()
                : "https://generativelanguage.googleapis.com";

        Duration connectTimeout = properties.connectTimeout() != null
                ? properties.connectTimeout()
                : Duration.ofMillis(3000);

        Duration readTimeout = properties.readTimeout() != null
                ? properties.readTimeout()
                : Duration.ofMillis(20000);

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }
}
