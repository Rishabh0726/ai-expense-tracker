package com.expensetracker.userservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private JwtTokenService jwtTokenService;

    private PasswordEncoder passwordEncoder;
    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        userService = new UserServiceImpl(userRepository, passwordEncoder, jwtTokenService, new UserMapper());
    }

    @Test
    void register_validRequest_normalizesEmailAndHashesPassword() {
        RegisterRequest request = new RegisterRequest("  Rishabh Tiwari  ", "  Rishabh@Example.COM ", "SecureP@ss123");
        when(userRepository.existsByEmail("rishabh@example.com")).thenReturn(false);

        UUID id = UUID.randomUUID();
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(id);
            u.setCreatedAt(LocalDateTime.of(2026, 11, 28, 12, 0));
            return u;
        });

        RegisterResponse response = userService.register(request);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User persisted = captor.getValue();

        assertThat(persisted.getEmail()).isEqualTo("rishabh@example.com");
        assertThat(persisted.getFullName()).isEqualTo("Rishabh Tiwari");
        assertThat(persisted.getPasswordHash()).startsWith("$2");
        assertThat(passwordEncoder.matches("SecureP@ss123", persisted.getPasswordHash())).isTrue();
        assertThat(response.id()).isEqualTo(id);
        assertThat(response.email()).isEqualTo("rishabh@example.com");
    }

    @Test
    void register_duplicateEmail_throwsDuplicateResourceException() {
        RegisterRequest request = new RegisterRequest("User", "user@example.com", "SecureP@ss123");
        when(userRepository.existsByEmail("user@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.register(request))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void register_concurrentDuplicateEmail_translatesDataIntegrityViolationToConflict() {
        RegisterRequest request = new RegisterRequest("User", "user@example.com", "SecureP@ss123");
        when(userRepository.existsByEmail("user@example.com")).thenReturn(false);
        SQLException sqlEx = new SQLException("Duplicate entry 'user@example.com' for key 'uk_users_email'", "23000", 1062);
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("constraint", sqlEx));

        assertThatThrownBy(() -> userService.register(request))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void register_unrelatedDataIntegrityViolation_isNotMisclassified() {
        RegisterRequest request = new RegisterRequest("User", "user@example.com", "SecureP@ss123");
        when(userRepository.existsByEmail("user@example.com")).thenReturn(false);
        SQLException sqlEx = new SQLException("Data too long for column 'full_name'", "22001", 1406);
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("other error", sqlEx));

        assertThatThrownBy(() -> userService.register(request))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void register_passwordExceeding72Bytes_throwsInvalidRequestException() {
        String seventyThreeBytes = "é".repeat(37); // 74 UTF-8 bytes, 37 chars
        RegisterRequest request = new RegisterRequest("User", "user@example.com", seventyThreeBytes);

        assertThatThrownBy(() -> userService.register(request))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void login_validCredentials_returnsJwtAuthResponse() {
        UUID userId = UUID.randomUUID();
        User user = new User("Rishabh", "rishabh@example.com", passwordEncoder.encode("SecureP@ss123"));
        user.setId(userId);
        when(userRepository.findByEmail("rishabh@example.com")).thenReturn(Optional.of(user));
        when(jwtTokenService.generateToken(userId)).thenReturn("signed.jwt.token");
        when(jwtTokenService.getExpirationSeconds()).thenReturn(3600L);

        AuthResponse response = userService.login(new LoginRequest("RISHABH@example.com", "SecureP@ss123"));

        assertThat(response.token()).isEqualTo("signed.jwt.token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(3600L);
    }

    @Test
    void login_wrongPassword_throwsGenericInvalidCredentialsException() {
        User user = new User("Rishabh", "rishabh@example.com", passwordEncoder.encode("SecureP@ss123"));
        user.setId(UUID.randomUUID());
        when(userRepository.findByEmail("rishabh@example.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> userService.login(new LoginRequest("rishabh@example.com", "WrongPassword")))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void login_unknownEmail_throwsGenericInvalidCredentialsException() {
        when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.login(new LoginRequest("missing@example.com", "SecureP@ss123")))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void updateCurrentUser_validRequest_updatesOnlyFullName() {
        UUID userId = UUID.randomUUID();
        User user = new User("Old Name", "rishabh@example.com", "hashed");
        user.setId(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserProfileResponse updated = userService.updateCurrentUser(userId, new UpdateProfileRequest("  New Name "));

        assertThat(updated.fullName()).isEqualTo("New Name");
        assertThat(updated.email()).isEqualTo("rishabh@example.com");
    }

    @Test
    void getPublicUser_missingUser_throwsResourceNotFoundException() {
        UUID missingId = UUID.randomUUID();
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getPublicUser(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getPublicUser_existingUser_returnsLimitedFieldsOnly() {
        UUID userId = UUID.randomUUID();
        User user = new User("Rishabh", "rishabh@example.com", "secret-hash");
        user.setId(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        PublicUserResponse response = userService.getPublicUser(userId);

        assertThat(response.id()).isEqualTo(userId);
        assertThat(response.fullName()).isEqualTo("Rishabh");
    }
}
