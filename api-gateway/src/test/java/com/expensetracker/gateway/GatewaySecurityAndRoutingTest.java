package com.expensetracker.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewaySecurityAndRoutingTest {

    private static final String TEST_SECRET = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
    private static final String ISSUER = "ai-expense-tracker";
    private static final String AUDIENCE = "ai-expense-tracker-api";

    private static HttpServer mockUserService;
    private static int mockUserPort;
    private static final AtomicReference<String> lastSeenPathAndQuery = new AtomicReference<>();
    private static final AtomicReference<String> lastSeenAuthHeader = new AtomicReference<>();
    private static final AtomicReference<String> lastSeenServiceTokenHeader = new AtomicReference<>();

    @Autowired
    private SecretKey jwtSecretKey;

    private WebTestClient webTestClient;

    @Autowired
    void setApplicationContext(ApplicationContext context) {
        this.webTestClient = WebTestClient.bindToApplicationContext(context).build();
    }

    @BeforeAll
    static void startMockUserService() throws IOException {
        mockUserService = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockUserPort = mockUserService.getAddress().getPort();
        mockUserService.createContext("/", exchange -> {
            String query = exchange.getRequestURI().getRawQuery();
            lastSeenPathAndQuery.set(exchange.getRequestURI().getRawPath() + (query != null ? "?" + query : ""));
            lastSeenAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastSeenServiceTokenHeader.set(exchange.getRequestHeaders().getFirst("X-Service-Token"));

            int status = 200;
            String body = "{\"ok\":true}";
            if ("/api/auth/register".equals(exchange.getRequestURI().getPath())) {
                status = 201;
                body = "{\"id\":\"550e8400-e29b-41d4-a716-446655440000\"}";
            } else if ("/api/auth/login".equals(exchange.getRequestURI().getPath())) {
                status = 200;
                body = "{\"token\":\"test\"}";
            } else if ("/api/users/conflict".equals(exchange.getRequestURI().getPath())) {
                status = 409;
                body = "{\"status\":409,\"message\":\"Conflict\"}";
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        mockUserService.start();
    }

    @AfterAll
    static void stopMockUserService() {
        if (mockUserService != null) {
            mockUserService.stop(0);
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("jwt.secret", () -> TEST_SECRET);
        registry.add("jwt.issuer", () -> ISSUER);
        registry.add("jwt.audience", () -> AUDIENCE);
        registry.add("USER_SERVICE_URL", () -> "http://127.0.0.1:" + mockUserPort);
        registry.add("EXPENSE_SERVICE_URL", () -> "http://127.0.0.1:19999");
        registry.add("ANALYTICS_SERVICE_URL", () -> "http://127.0.0.1:19998");
        registry.add("SPLITTING_SERVICE_URL", () -> "http://127.0.0.1:19997");
        registry.add("ALERT_SERVICE_URL", () -> "http://127.0.0.1:19996");
    }

    @Test
    void register_withoutJwt_routesToUserServiceAndReturns201() {
        webTestClient.post().uri("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"email\":\"a@b.com\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody().jsonPath("$.id").isEqualTo("550e8400-e29b-41d4-a716-446655440000");
    }

    @Test
    void login_withoutJwt_routesToUserServiceAndReturns200() {
        webTestClient.post().uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"email\":\"a@b.com\"}")
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void unapprovedAuthEndpoint_withoutJwt_isRejected() {
        webTestClient.post().uri("/api/auth/other")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void protectedEndpoint_withoutJwt_returns401Json() {
        webTestClient.get().uri("/api/users/me")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.path").isEqualTo("/api/users/me");
    }

    @Test
    void protectedEndpoint_withValidJwt_forwardsBearerStripsInternalHeadersAndPreservesQuery() {
        String token = createToken(UUID.randomUUID().toString(), Instant.now().plusSeconds(3600));

        webTestClient.get().uri("/api/users/me?include=profile")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("X-Service-Token", "evil-spoof")
                .exchange()
                .expectStatus().isOk();

        assertThat(lastSeenPathAndQuery.get()).isEqualTo("/api/users/me?include=profile");
        assertThat(lastSeenAuthHeader.get()).isEqualTo("Bearer " + token);
        assertThat(lastSeenServiceTokenHeader.get()).isNull();
    }

    @Test
    void protectedEndpoint_preservesDownstreamErrorStatus() {
        String token = createToken(UUID.randomUUID().toString(), Instant.now().plusSeconds(3600));

        webTestClient.get().uri("/api/users/conflict")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.status").isEqualTo(409);
    }

    @Test
    void internalEndpoints_evenWithValidJwt_areDenied() {
        String token = createToken(UUID.randomUUID().toString(), Instant.now().plusSeconds(3600));

        webTestClient.get().uri("/internal/expenses/category-total")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isForbidden();

        webTestClient.post().uri("/internal/alerts/evaluate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void unavailableDownstreamService_returnsControlled503() {
        String token = createToken(UUID.randomUUID().toString(), Instant.now().plusSeconds(3600));

        webTestClient.get().uri("/api/expenses")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isEqualTo(503)
                .expectBody()
                .jsonPath("$.status").isEqualTo(503);
    }

    private String createToken(String subject, Instant expiresAt) {
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .audience(List.of(AUDIENCE))
                .subject(subject)
                .issuedAt(now)
                .expiresAt(expiresAt)
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
