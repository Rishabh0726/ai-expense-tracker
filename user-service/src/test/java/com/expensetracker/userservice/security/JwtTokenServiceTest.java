package com.expensetracker.userservice.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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

class JwtTokenServiceTest {

    private static final String BASE64_SECRET = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    private static final String ISSUER = "ai-expense-tracker";
    private static final String AUDIENCE = "ai-expense-tracker-api";

    private JwtConfig jwtConfig;
    private JwtProperties properties;
    private JwtDecoder jwtDecoder;
    private SecretKey secretKey;

    @BeforeEach
    void setUp() {
        jwtConfig = new JwtConfig();
        properties = new JwtProperties(BASE64_SECRET, ISSUER, AUDIENCE, 3600L);
        secretKey = jwtConfig.jwtSecretKey(properties);
        jwtDecoder = jwtConfig.jwtDecoder(secretKey, properties);
    }

    @Test
    void generateAndDecode_validToken_verifiesClaimsAndOneHourExpiration() {
        Instant fixedNow = Instant.now();
        Clock fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC);
        JwtTokenService tokenService = new JwtTokenService(jwtConfig.jwtEncoder(secretKey), properties, fixedClock);
        UUID userId = UUID.randomUUID();

        String token = tokenService.generateToken(userId);
        Jwt decoded = jwtDecoder.decode(token);

        assertThat(decoded.getSubject()).isEqualTo(userId.toString());
        assertThat(decoded.getClaimAsString("iss")).isEqualTo(ISSUER);
        assertThat(decoded.getAudience()).containsExactly(AUDIENCE);
        assertThat(decoded.getIssuedAt()).isEqualTo(fixedNow.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        assertThat(decoded.getExpiresAt())
                .isEqualTo(fixedNow.plusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    @Test
    void decode_expiredToken_rejectsToken() {
        Instant twoHoursAgo = Instant.now().minusSeconds(7200);
        Clock expiredClock = Clock.fixed(twoHoursAgo, ZoneOffset.UTC);
        JwtTokenService tokenService = new JwtTokenService(jwtConfig.jwtEncoder(secretKey), properties, expiredClock);

        String expiredToken = tokenService.generateToken(UUID.randomUUID());

        assertThatThrownBy(() -> jwtDecoder.decode(expiredToken))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_tamperedToken_rejectsToken() {
        JwtTokenService tokenService = new JwtTokenService(jwtConfig.jwtEncoder(secretKey), properties, Clock.systemUTC());
        String token = tokenService.generateToken(UUID.randomUUID());
        String[] parts = token.split("\\.");
        assertThat(parts).hasSize(3);

        byte[] originalSigBytes = Base64.getUrlDecoder().decode(parts[2]);
        byte[] tamperedSigBytes = originalSigBytes.clone();
        tamperedSigBytes[0] = (byte) (tamperedSigBytes[0] ^ 0x01);

        assertThat(tamperedSigBytes).isNotEqualTo(originalSigBytes);

        String tamperedSig = Base64.getUrlEncoder().withoutPadding().encodeToString(tamperedSigBytes);
        String tampered = parts[0] + "." + parts[1] + "." + tamperedSig;

        assertThatThrownBy(() -> jwtDecoder.decode(tampered))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_wrongIssuer_rejectsToken() {
        JwtProperties otherIssuerProps = new JwtProperties(BASE64_SECRET, "wrong-issuer", AUDIENCE, 3600L);
        JwtTokenService otherIssuerService = new JwtTokenService(
                jwtConfig.jwtEncoder(secretKey), otherIssuerProps, Clock.systemUTC());

        String token = otherIssuerService.generateToken(UUID.randomUUID());

        assertThatThrownBy(() -> jwtDecoder.decode(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_wrongAudience_rejectsToken() {
        JwtProperties otherAudProps = new JwtProperties(BASE64_SECRET, ISSUER, "wrong-audience", 3600L);
        JwtTokenService otherAudService = new JwtTokenService(
                jwtConfig.jwtEncoder(secretKey), otherAudProps, Clock.systemUTC());

        String token = otherAudService.generateToken(UUID.randomUUID());

        assertThatThrownBy(() -> jwtDecoder.decode(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decode_nonUuidSubject_rejectsToken() {
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .audience(List.of(AUDIENCE))
                .subject("not-a-uuid")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();

        assertThatThrownBy(() -> jwtDecoder.decode(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void jwtSecretKey_weakSecret_throwsIllegalStateException() {
        String shortSecret = Base64.getEncoder().encodeToString("too-short".getBytes());
        JwtProperties weakProps = new JwtProperties(shortSecret, ISSUER, AUDIENCE, 3600L);

        assertThatThrownBy(() -> jwtConfig.jwtSecretKey(weakProps))
                .isInstanceOf(IllegalStateException.class);
    }
}
