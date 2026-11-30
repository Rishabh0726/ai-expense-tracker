package com.expensetracker.analyticsservice.config;

import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(ExpenseClientProperties.class)
public class ExpenseClientConfig {

    @Bean
    public RestClient expenseRestClient(ExpenseClientProperties properties) {
        String baseUrl = properties.url() != null && !properties.url().isBlank()
                ? properties.url()
                : "http://expense-service:8082";

        Duration connectTimeout = properties.connectTimeout() != null
                ? properties.connectTimeout()
                : Duration.ofMillis(2000);

        Duration readTimeout = properties.readTimeout() != null
                ? properties.readTimeout()
                : Duration.ofMillis(3000);

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }
}
