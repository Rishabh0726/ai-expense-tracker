package com.expensetracker.splittingservice.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Base64;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class JwtConfigTest {

    private JwtConfig jwtConfig;

    @BeforeEach
    void setUp() {
        jwtConfig = new JwtConfig();
    }

    @Test
    @DisplayName("Valid Base64 256-bit secret creates SecretKeySpec")
    void jwtSecretKey_validBase64_createsSecretKey() {
        String secret = Base64.getEncoder().encodeToString("12345678901234567890123456789012".getBytes());
        JwtProperties props = new JwtProperties(secret, "ai-expense-tracker", "ai-expense-tracker-api");

        SecretKey key = jwtConfig.jwtSecretKey(props);
        assertNotNull(key);
        assertEquals("HmacSHA256", key.getAlgorithm());
    }

    @Test
    @DisplayName("Blank or null secret throws IllegalStateException")
    void jwtSecretKey_blankOrNull_throwsIllegalStateException() {
        JwtProperties p1 = new JwtProperties(null, "issuer", "audience");
        assertThrows(IllegalStateException.class, () -> jwtConfig.jwtSecretKey(p1));

        JwtProperties p2 = new JwtProperties("  ", "issuer", "audience");
        assertThrows(IllegalStateException.class, () -> jwtConfig.jwtSecretKey(p2));
    }

    @Test
    @DisplayName("Invalid Base64 secret throws IllegalStateException")
    void jwtSecretKey_invalidBase64_throwsIllegalStateException() {
        JwtProperties props = new JwtProperties("not-valid-base64!@#$", "issuer", "audience");
        assertThrows(IllegalStateException.class, () -> jwtConfig.jwtSecretKey(props));
    }

    @Test
    @DisplayName("Secret under 256 bits throws IllegalStateException")
    void jwtSecretKey_tooShort_throwsIllegalStateException() {
        String shortSecret = Base64.getEncoder().encodeToString("too-short-key".getBytes());
        JwtProperties props = new JwtProperties(shortSecret, "issuer", "audience");
        assertThrows(IllegalStateException.class, () -> jwtConfig.jwtSecretKey(props));
    }

    @Test
    @DisplayName("Decoder is built with secret key and valid properties")
    void jwtDecoder_buildsConfiguredDecoder() {
        String secret = Base64.getEncoder().encodeToString("12345678901234567890123456789012".getBytes());
        JwtProperties props = new JwtProperties(secret, "ai-expense-tracker", "ai-expense-tracker-api");
        SecretKey key = jwtConfig.jwtSecretKey(props);

        JwtDecoder decoder = jwtConfig.jwtDecoder(key, props);
        assertNotNull(decoder);
    }
}
