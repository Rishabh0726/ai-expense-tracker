package com.expensetracker.alertservice.security;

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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

class JwtConfigTest {

    private static final String BASE64_SECRET = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    private static final String ISSUER = "ai-expense-tracker";
    private static final String AUDIENCE = "ai-expense-tracker-api";

    private JwtConfig jwtConfig;
    private JwtProperties properties;
    private SecretKey secretKey;
    private JwtDecoder decoder;
    private JwtEncoder encoder;

    @BeforeEach
    void setUp() {
        properties = new JwtProperties(BASE64_SECRET, ISSUER, AUDIENCE);
        jwtConfig = new JwtConfig(properties);
        secretKey = jwtConfig.jwtSecretKey();
        decoder = jwtConfig.jwtDecoder(secretKey);
        encoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
    }

    private String encode(MacAlgorithm algorithm, String issuer, List<String> audience, String subject,
                          Instant issuedAt, Instant expiresAt) {
        JwsHeader header = JwsHeader.with(algorithm).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(audience)
                .subject(subject)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    @Test
    void jwtSecretKey_validBase64_createsHmacKey() {
        SecretKey key = jwtConfig.jwtSecretKey();
        assertThat(key.getAlgorithm()).isEqualTo("HmacSHA256");
        assertThat(key.getEncoded()).hasSize(32);
    }

    @Test
    void jwtSecretKey_shortSecret_throwsIllegalArgumentException() {
        String shortSecret = Base64.getEncoder().encodeToString("too-short".getBytes());
        JwtProperties badProps = new JwtProperties(shortSecret, ISSUER, AUDIENCE);
        JwtConfig badConfig = new JwtConfig(badProps);

        assertThatThrownBy(badConfig::jwtSecretKey)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 256 bits");
    }

    @Test
    void decode_validToken_succeeds() {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        String token = encode(MacAlgorithm.HS256, ISSUER, List.of(AUDIENCE), userId.toString(), now, now.plusSeconds(3600));

        Jwt jwt = decoder.decode(token);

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

        assertThatThrownBy(() -> decoder.decode(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_tamperedJwt_byteFlipped_throwsJwtException() {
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

        assertThatThrownBy(() -> decoder.decode(tamperedToken))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_wrongIssuer_throwsJwtException() {
        Instant now = Instant.now();
        String token = encode(MacAlgorithm.HS256, "wrong-issuer", List.of(AUDIENCE), UUID.randomUUID().toString(),
                now, now.plusSeconds(3600));

        assertThatThrownBy(() -> decoder.decode(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_wrongAudience_throwsJwtException() {
        Instant now = Instant.now();
        String token = encode(MacAlgorithm.HS256, ISSUER, List.of("wrong-audience"), UUID.randomUUID().toString(),
                now, now.plusSeconds(3600));

        assertThatThrownBy(() -> decoder.decode(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_invalidSubjectNonUuid_throwsJwtException() {
        Instant now = Instant.now();
        String token = encode(MacAlgorithm.HS256, ISSUER, List.of(AUDIENCE), "not-a-valid-uuid",
                now, now.plusSeconds(3600));

        assertThatThrownBy(() -> decoder.decode(token))
                .isInstanceOf(JwtException.class);
    }
}
