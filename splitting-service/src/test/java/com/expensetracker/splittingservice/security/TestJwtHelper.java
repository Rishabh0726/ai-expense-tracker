package com.expensetracker.splittingservice.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

public final class TestJwtHelper {

    public static final String TEST_SECRET = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";
    public static final String TEST_ISSUER = "ai-expense-tracker";
    public static final String TEST_AUDIENCE = "ai-expense-tracker-api";

    private TestJwtHelper() {
    }

    public static String generateValidToken(UUID userId) {
        return generateToken(userId.toString(), TEST_ISSUER, List.of(TEST_AUDIENCE), 3600);
    }

    public static String generateTokenWithInvalidSubject(String subject) {
        return generateToken(subject, TEST_ISSUER, List.of(TEST_AUDIENCE), 3600);
    }

    public static String generateTokenWithInvalidIssuer(UUID userId) {
        return generateToken(userId.toString(), "untrusted-issuer", List.of(TEST_AUDIENCE), 3600);
    }

    public static String generateTokenWithInvalidAudience(UUID userId) {
        return generateToken(userId.toString(), TEST_ISSUER, List.of("wrong-audience"), 3600);
    }

    public static String generateExpiredToken(UUID userId) {
        return generateToken(userId.toString(), TEST_ISSUER, List.of(TEST_AUDIENCE), -3600);
    }

    public static String generateTokenWithoutExpiration(UUID userId) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(TEST_SECRET);
            SecretKey key = new SecretKeySpec(keyBytes, "HmacSHA256");
            MACSigner signer = new MACSigner(key);

            long nowMillis = System.currentTimeMillis();
            JWTClaimsSet claimsSet = new JWTClaimsSet.Builder()
                    .issuer(TEST_ISSUER)
                    .audience(List.of(TEST_AUDIENCE))
                    .subject(userId.toString())
                    .issueTime(new Date(nowMillis))
                    .build();

            SignedJWT signedJWT = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claimsSet);
            signedJWT.sign(signer);
            return signedJWT.serialize();
        } catch (Exception ex) {
            throw new RuntimeException("Failed to generate test JWT", ex);
        }
    }

    private static String generateToken(String subject, String issuer, List<String> audience, int expirySeconds) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(TEST_SECRET);
            SecretKey key = new SecretKeySpec(keyBytes, "HmacSHA256");
            MACSigner signer = new MACSigner(key);

            long nowMillis = System.currentTimeMillis();
            JWTClaimsSet claimsSet = new JWTClaimsSet.Builder()
                    .issuer(issuer)
                    .audience(audience)
                    .subject(subject)
                    .issueTime(new Date(nowMillis))
                    .expirationTime(new Date(nowMillis + (expirySeconds * 1000L)))
                    .build();

            SignedJWT signedJWT = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claimsSet);
            signedJWT.sign(signer);
            return signedJWT.serialize();
        } catch (Exception ex) {
            throw new RuntimeException("Failed to generate test JWT", ex);
        }
    }
}
