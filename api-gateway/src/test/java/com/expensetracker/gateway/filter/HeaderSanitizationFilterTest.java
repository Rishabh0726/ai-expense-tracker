package com.expensetracker.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

class HeaderSanitizationFilterTest {

    @Test
    void filter_stripsInternalAndIdentityHeadersWhilePreservingAuthorization() {
        HeaderSanitizationFilter filter = new HeaderSanitizationFilter();
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer valid.jwt.token")
                .header("X-Service-Token", "spoofed-secret")
                .header("X-User-Id", "spoofed-user")
                .header("X-User-Email", "spoofed@example.com")
                .header("X-Forwarded-User", "admin")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();
        GatewayFilterChain chain = ex -> {
            captured.set(ex);
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();

        HttpHeaders forwardedHeaders = captured.get().getRequest().getHeaders();
        assertThat(forwardedHeaders.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer valid.jwt.token");
        assertThat(forwardedHeaders.containsHeader("X-Service-Token")).isFalse();
        assertThat(forwardedHeaders.containsHeader("X-User-Id")).isFalse();
        assertThat(forwardedHeaders.containsHeader("X-User-Email")).isFalse();
        assertThat(forwardedHeaders.containsHeader("X-Forwarded-User")).isFalse();
    }
}
