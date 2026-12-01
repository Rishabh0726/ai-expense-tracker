package com.expensetracker.splittingservice.config;

import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(UserClientProperties.class)
public class UserClientConfig {

    @Bean
    public RestClient userRestClient(UserClientProperties properties) {
        String baseUrl = properties.url() != null && !properties.url().isBlank()
                ? properties.url()
                : "http://user-service:8081";

        Duration connectTimeout = properties.connectTimeout() != null
                ? properties.connectTimeout()
                : Duration.ofSeconds(2);

        Duration readTimeout = properties.readTimeout() != null
                ? properties.readTimeout()
                : Duration.ofSeconds(3);

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }
}
