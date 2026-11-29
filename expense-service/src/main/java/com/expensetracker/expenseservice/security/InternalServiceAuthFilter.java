package com.expensetracker.expenseservice.security;

import com.expensetracker.expenseservice.exception.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

@Component
public class InternalServiceAuthFilter extends OncePerRequestFilter {

    public static final String SERVICE_TOKEN_HEADER = "X-Service-Token";

    private final byte[] expectedSecretBytes;
    private final JsonMapper jsonMapper;

    public InternalServiceAuthFilter(
            @Value("${internal.service-secret}") String serviceSecret,
            JsonMapper jsonMapper) {
        if (serviceSecret == null || serviceSecret.isBlank()) {
            throw new IllegalStateException("INTERNAL_SERVICE_SECRET must be configured and non-blank");
        }
        this.expectedSecretBytes = serviceSecret.getBytes(StandardCharsets.UTF_8);
        this.jsonMapper = jsonMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path == null || !path.startsWith("/internal/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String provided = request.getHeader(SERVICE_TOKEN_HEADER);
        if (provided == null || !MessageDigest.isEqual(
                expectedSecretBytes,
                provided.getBytes(StandardCharsets.UTF_8))) {
            ErrorResponse body = new ErrorResponse(
                    LocalDateTime.now(ZoneOffset.UTC),
                    HttpStatus.FORBIDDEN.value(),
                    HttpStatus.FORBIDDEN.getReasonPhrase(),
                    "Valid internal service credential is required",
                    null,
                    request.getRequestURI()
            );
            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            jsonMapper.writeValue(response.getWriter(), body);
            return;
        }
        filterChain.doFilter(request, response);
    }
}
