package com.expensetracker.alertservice.security;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {

    private final JwtProperties properties;

    public JwtConfig(JwtProperties properties) {
        this.properties = properties;
    }

    @Bean
    public SecretKey jwtSecretKey() {
        byte[] decodedKey;
        try {
            decodedKey = Base64.getDecoder().decode(properties.secret());
        } catch (IllegalArgumentException e) {
            decodedKey = properties.secret().getBytes(StandardCharsets.UTF_8);
        }

        if (decodedKey.length < 32) {
            throw new IllegalArgumentException("JWT secret key must be at least 256 bits (32 bytes)");
        }

        return new SecretKeySpec(decodedKey, "HmacSHA256");
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey jwtSecretKey) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSecretKey).build();

        OAuth2TokenValidator<Jwt> defaultValidator = JwtValidators.createDefault();
        OAuth2TokenValidator<Jwt> issuerValidator = new JwtClaimValidator<String>(
                JwtClaimNames.ISS,
                iss -> iss != null && iss.equals(properties.issuer())
        );
        OAuth2TokenValidator<Jwt> audienceValidator = new JwtClaimValidator<Object>(
                JwtClaimNames.AUD,
                aud -> {
                    if (aud instanceof String s) {
                        return s.equals(properties.audience());
                    }
                    if (aud instanceof java.util.Collection<?> c) {
                        return c.contains(properties.audience());
                    }
                    return false;
                }
        );
        OAuth2TokenValidator<Jwt> uuidSubjectValidator = new JwtClaimValidator<String>(
                JwtClaimNames.SUB,
                sub -> {
                    if (sub == null || sub.isBlank()) {
                        return false;
                    }
                    try {
                        UUID.fromString(sub);
                        return true;
                    } catch (IllegalArgumentException e) {
                        return false;
                    }
                }
        );

        OAuth2TokenValidator<Jwt> delegatingValidator = new DelegatingOAuth2TokenValidator<>(
                defaultValidator,
                issuerValidator,
                audienceValidator,
                uuidSubjectValidator
        );

        decoder.setJwtValidator(delegatingValidator);
        return decoder;
    }
}
