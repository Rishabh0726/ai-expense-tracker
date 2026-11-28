package com.expensetracker.userservice.service;

import com.expensetracker.userservice.dto.AuthResponse;
import com.expensetracker.userservice.dto.LoginRequest;
import com.expensetracker.userservice.dto.PublicUserResponse;
import com.expensetracker.userservice.dto.RegisterRequest;
import com.expensetracker.userservice.dto.RegisterResponse;
import com.expensetracker.userservice.dto.UpdateProfileRequest;
import com.expensetracker.userservice.dto.UserProfileResponse;
import com.expensetracker.userservice.entity.User;
import com.expensetracker.userservice.exception.DuplicateResourceException;
import com.expensetracker.userservice.exception.InvalidCredentialsException;
import com.expensetracker.userservice.exception.InvalidRequestException;
import com.expensetracker.userservice.exception.ResourceNotFoundException;
import com.expensetracker.userservice.mapper.UserMapper;
import com.expensetracker.userservice.repository.UserRepository;
import com.expensetracker.userservice.security.JwtTokenService;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserServiceImpl implements UserService {

    private static final Logger log = LoggerFactory.getLogger(UserServiceImpl.class);
    private static final int BCRYPT_MAX_BYTES = 72;
    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final UserMapper userMapper;

    public UserServiceImpl(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            UserMapper userMapper) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.userMapper = userMapper;
    }

    @Override
    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        validatePasswordByteLength(request.password());

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new DuplicateResourceException("Email is already registered");
        }

        String passwordHash = passwordEncoder.encode(request.password());
        User user = new User(request.fullName().trim(), normalizedEmail, passwordHash);

        try {
            User savedUser = userRepository.saveAndFlush(user);
            log.info("User registered: userId={}", savedUser.getId());
            return userMapper.toRegisterResponse(savedUser);
        } catch (DataIntegrityViolationException ex) {
            if (isDuplicateEmailViolation(ex)) {
                throw new DuplicateResourceException("Email is already registered");
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.email());

        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new InvalidCredentialsException(INVALID_CREDENTIALS_MESSAGE));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new InvalidCredentialsException(INVALID_CREDENTIALS_MESSAGE);
        }

        String token = jwtTokenService.generateToken(user.getId());
        log.info("User authenticated: userId={}", user.getId());
        return new AuthResponse(token, "Bearer", jwtTokenService.getExpirationSeconds());
    }

    @Override
    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUser(UUID userId) {
        User user = findUserById(userId);
        return userMapper.toProfileResponse(user);
    }

    @Override
    @Transactional
    public UserProfileResponse updateCurrentUser(UUID userId, UpdateProfileRequest request) {
        User user = findUserById(userId);
        user.setFullName(request.fullName().trim());
        User updated = userRepository.saveAndFlush(user);
        log.info("User profile updated: userId={}", updated.getId());
        return userMapper.toProfileResponse(updated);
    }

    @Override
    @Transactional(readOnly = true)
    public PublicUserResponse getPublicUser(UUID userId) {
        User user = findUserById(userId);
        return userMapper.toPublicResponse(user);
    }

    private User findUserById(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private void validatePasswordByteLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new InvalidRequestException("Password must not exceed 72 UTF-8 bytes");
        }
    }

    private boolean isDuplicateEmailViolation(DataIntegrityViolationException ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof SQLException sqlEx) {
                String sqlState = sqlEx.getSQLState();
                int errorCode = sqlEx.getErrorCode();
                String message = sqlEx.getMessage() != null ? sqlEx.getMessage().toLowerCase(Locale.ROOT) : "";
                if ("23000".equals(sqlState) && (errorCode == 1062 || message.contains("uk_users_email")
                        || message.contains("duplicate entry"))) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }
}
