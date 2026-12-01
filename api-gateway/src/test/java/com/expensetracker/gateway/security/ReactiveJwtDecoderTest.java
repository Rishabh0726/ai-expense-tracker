package com.expensetracker.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;

class ReactiveJwtDecoderTest {

    private static final String BASE64_SECRET = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    private static final String ISSUER = "ai-expense-tracker";
    private static final String AUDIENCE = "ai-expense-tracker-api";

    private JwtConfig jwtConfig;
    private JwtProperties properties;
    private SecretKey secretKey;
    private ReactiveJwtDecoder decoder;
    private JwtEncoder encoder;

    @BeforeEach
    void setUp() {
        jwtConfig = new JwtConfig();
        properties = new JwtProperties(BASE64_SECRET, ISSUER, AUDIENCE);
        secretKey = jwtConfig.jwtSecretKey(properties);
        decoder = jwtConfig.reactiveJwtDecoder(secretKey, properties);
        encoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
    }

    @Test
    void decode_validHs256Jwt_succeeds() {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        String token = encode(MacAlgorithm.HS256, ISSUER, List.of(AUDIENCE), userId.toString(), now, now.plusSeconds(3600));

        Jwt jwt = decoder.decode(token).block();

        assertThat(jwt).isNotNull();
        assertThat(jwt.getSubject()).isEqualTo(userId.toString());
        assertThat(jwt.getClaimAsString("iss")).isEqualTo(ISSUER);
        assertThat(jwt.getAudience()).containsExactly(AUDIENCE);
    }

    @Test
    void decode_expiredJwt_throwsJwtException() {
        Instant past = Instant.now().minusSeconds(7200);
        String token = encode(MacAlgorithm.HS256, ISSUER, List.of(AUDIENCE), UUID.randomUUID().toString(),
                past, past.plusSeconds(3600));

        assertThatThrownBy(() -> decoder.decode(token).block())
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_tamperedJwt_throwsJwtException() {
        Instant now = Instant.now();
        String token = encode(MacAlgorithm.HS256, ISSUER, List.of(AUDIENCE), UUID.randomUUID().toString(),
                now, now.plusSeconds(3600));

        String[] parts = token.split("\\.");
        assertThat(parts).hasSize(3);

        byte[] originalSigBytes = Base64.getUrlDecoder().decode(parts[2]);
        byte[] tamperedSigBytes = originalSigBytes.clone();
        tamperedSigBytes[0] = (byte) (tamperedSigBytes[0] ^ 0x01);

        assertThat(tamperedSigBytes).isNotEqualTo(originalSigBytes);

        String tamperedSig = Base64.getUrlEncoder().withoutPadding().encodeToString(tamperedSigBytes);
        String tamperedToken = parts[0] + "." + parts[1] + "." + tamperedSig;

        assertThatThrownBy(() -> decoder.decode(tamperedToken).block())
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_wrongIssuer_throwsJwtException() {
        Instant now = Instant.now();
        String token = encode(MacAlgorithm.HS256, "wrong-issuer", List.of(AUDIENCE), UUID.randomUUID().toString(),
                now, now.plusSeconds(3600));

        assertThatThrownBy(() -> decoder.decode(token).block())
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_wrongAudience_throwsJwtException() {
        Instant now = Instant.now();
        String token = encode(MacAlgorithm.HS256, ISSUER, List.of("wrong-audience"), UUID.randomUUID().toString(),
                now, now.plusSeconds(3600));

        assertThatThrownBy(() -> decoder.decode(token).block())
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_missingExpiration_throwsJwtException() {
        Instant now = Instant.now();
        String token = encode(MacAlgorithm.HS256, ISSUER, List.of(AUDIENCE), UUID.randomUUID().toString(),
                now, null);

        assertThatThrownBy(() -> decoder.decode(token).block())
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_nonUuidSubject_throwsJwtException() {
        Instant now = Instant.now();
        String token = encode(MacAlgorithm.HS256, ISSUER, List.of(AUDIENCE), "not-a-uuid",
                now, now.plusSeconds(3600));

        assertThatThrownBy(() -> decoder.decode(token).block())
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_unsupportedAlgorithmHs512_throwsJwtException() {
        SecretKey hs512Key = new SecretKeySpec(
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef".getBytes(),
                "HmacSHA512");
        JwtEncoder hs512Encoder = new NimbusJwtEncoder(new ImmutableSecret<>(hs512Key));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .audience(List.of(AUDIENCE))
                .subject(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .build();
        String token = hs512Encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS512).build(), claims))
                .getTokenValue();

        assertThatThrownBy(() -> decoder.decode(token).block())
                .isInstanceOf(JwtException.class);
    }

    private String encode(
            MacAlgorithm alg,
            String issuer,
            List<String> audience,
            String subject,
            Instant issuedAt,
            Instant expiresAt) {
        JwtClaimsSet.Builder builder = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(audience)
                .subject(subject)
                .issuedAt(issuedAt);
        if (expiresAt != null) {
            builder.expiresAt(expiresAt);
        }
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(alg).build(), builder.build()))
                .getTokenValue();
    }
}
