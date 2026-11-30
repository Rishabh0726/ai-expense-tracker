package com.expensetracker.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.config.GatewayProperties;
import org.springframework.cloud.gateway.config.HttpClientProperties;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteLocator;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "jwt.issuer=ai-expense-tracker",
        "jwt.audience=ai-expense-tracker-api",
        "USER_SERVICE_URL=http://127.0.0.1:19999",
        "EXPENSE_SERVICE_URL=http://127.0.0.1:19998",
        "ANALYTICS_SERVICE_URL=http://127.0.0.1:19997",
        "SPLITTING_SERVICE_URL=http://127.0.0.1:19996",
        "ALERT_SERVICE_URL=http://127.0.0.1:19995"
})
class GatewayRouteConfigurationTest {

    @Autowired
    private RouteLocator routeLocator;

    @Autowired
    private GatewayProperties gatewayProperties;

    @Autowired(required = false)
    private HttpClientProperties httpClientProperties;

    @Value("${spring.cloud.gateway.server.webflux.httpclient.response-timeout:15s}")
    private String globalResponseTimeoutConfig;

    @Test
    void routes_configuredWithCorrectPrecedencePredicatesAndTimeouts() {
        // 1. Verify global response timeout configuration (15 seconds)
        assertThat(globalResponseTimeoutConfig).isEqualTo("15s");
        if (httpClientProperties != null && httpClientProperties.getResponseTimeout() != null) {
            assertThat(httpClientProperties.getResponseTimeout()).isEqualTo(Duration.ofSeconds(15));
        }

        // 2. Verify route definitions and predicates from GatewayProperties
        List<RouteDefinition> definitions = gatewayProperties.getRoutes();
        assertThat(definitions).isNotEmpty();

        RouteDefinition postDefinition = definitions.stream()
                .filter(r -> "analytics-insights-post-route".equals(r.getId()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("analytics-insights-post-route definition missing"));

        RouteDefinition trendsDefinition = definitions.stream()
                .filter(r -> "analytics-monthly-trends-route".equals(r.getId()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("analytics-monthly-trends-route definition missing"));

        RouteDefinition genericDefinition = definitions.stream()
                .filter(r -> "analytics-route".equals(r.getId()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("analytics-route definition missing"));

        // Verify Path and Method predicates
        assertThat(postDefinition.getPredicates())
                .anyMatch(p -> "Path".equalsIgnoreCase(p.getName()) && p.getArgs().toString().contains("/api/analytics/insights"))
                .anyMatch(p -> "Method".equalsIgnoreCase(p.getName()) && p.getArgs().toString().contains("POST"));

        assertThat(trendsDefinition.getPredicates())
                .anyMatch(p -> "Path".equalsIgnoreCase(p.getName()) && p.getArgs().toString().contains("/api/analytics/monthly"))
                .anyMatch(p -> "Method".equalsIgnoreCase(p.getName()) && p.getArgs().toString().contains("GET"));

        assertThat(genericDefinition.getPredicates())
                .anyMatch(p -> "Path".equalsIgnoreCase(p.getName()) && p.getArgs().toString().contains("/api/analytics/**"));

        // 3. Verify compiled RouteLocator routes, precedence order, and metadata
        List<Route> routes = routeLocator.getRoutes().collectList().block();
        assertThat(routes).isNotNull();

        int postInsightIndex = -1;
        int monthlyTrendsIndex = -1;
        int genericAnalyticsIndex = -1;

        for (int i = 0; i < routes.size(); i++) {
            Route route = routes.get(i);
            if ("analytics-insights-post-route".equals(route.getId())) {
                postInsightIndex = i;
            } else if ("analytics-monthly-trends-route".equals(route.getId())) {
                monthlyTrendsIndex = i;
            } else if ("analytics-route".equals(route.getId())) {
                genericAnalyticsIndex = i;
            }
        }

        // Verify route precedence: specialized routes appear before generic route
        assertThat(postInsightIndex).isGreaterThanOrEqualTo(0);
        assertThat(monthlyTrendsIndex).isGreaterThanOrEqualTo(0);
        assertThat(genericAnalyticsIndex).isGreaterThanOrEqualTo(0);

        assertThat(postInsightIndex)
                .as("analytics-insights-post-route must precede generic analytics-route")
                .isLessThan(genericAnalyticsIndex);

        assertThat(monthlyTrendsIndex)
                .as("analytics-monthly-trends-route must precede generic analytics-route")
                .isLessThan(genericAnalyticsIndex);

        // 4. Verify route-specific timeout metadata
        Route postRoute = routes.get(postInsightIndex);
        assertThat(postRoute.getMetadata()).containsKey("response-timeout");
        assertThat(postRoute.getMetadata().get("response-timeout").toString()).isEqualTo("60000");

        Route trendsRoute = routes.get(monthlyTrendsIndex);
        assertThat(trendsRoute.getMetadata()).containsKey("response-timeout");
        assertThat(trendsRoute.getMetadata().get("response-timeout").toString()).isEqualTo("70000");

        // 5. Verify route predicate strings contain expected path and method patterns
        assertThat(postRoute.getPredicate().toString())
                .contains("/api/analytics/insights")
                .contains("POST");

        assertThat(trendsRoute.getPredicate().toString())
                .contains("/api/analytics/monthly")
                .contains("GET");
    }
}
