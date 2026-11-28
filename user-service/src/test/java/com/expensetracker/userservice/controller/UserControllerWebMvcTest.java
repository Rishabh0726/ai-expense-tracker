package com.expensetracker.userservice.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expensetracker.userservice.config.SecurityConfig;
import com.expensetracker.userservice.dto.PublicUserResponse;
import com.expensetracker.userservice.dto.RegisterResponse;
import com.expensetracker.userservice.dto.UserProfileResponse;
import com.expensetracker.userservice.exception.DuplicateResourceException;
import com.expensetracker.userservice.exception.GlobalExceptionHandler;
import com.expensetracker.userservice.exception.InvalidCredentialsException;
import com.expensetracker.userservice.exception.ResourceNotFoundException;
import com.expensetracker.userservice.security.JwtConfig;
import com.expensetracker.userservice.security.JwtTokenService;
import com.expensetracker.userservice.security.RestAccessDeniedHandler;
import com.expensetracker.userservice.security.RestAuthenticationEntryPoint;
import com.expensetracker.userservice.service.UserService;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {AuthController.class, UserController.class})
@Import({
        SecurityConfig.class,
        JwtConfig.class,
        JwtTokenService.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class
})
@TestPropertySource(properties = {
        "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "jwt.issuer=ai-expense-tracker",
        "jwt.audience=ai-expense-tracker-api",
        "jwt.expiration-seconds=3600"
})
class UserControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenService jwtTokenService;

    @MockitoBean
    private UserService userService;

    @Test
    void register_validPayload_returns201WithoutPasswordHash() throws Exception {
        UUID id = UUID.randomUUID();
        when(userService.register(any())).thenReturn(
                new RegisterResponse(id, "Rishabh Tiwari", "rishabh@example.com", LocalDateTime.of(2026, 11, 28, 12, 0)));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Rishabh Tiwari",
                                  "email": "rishabh@example.com",
                                  "password": "SecureP@ss123"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.email").value("rishabh@example.com"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void register_invalidPayload_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "",
                                  "email": "not-an-email",
                                  "password": "short"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.details").isArray());
    }

    @Test
    void register_duplicateEmail_returns409() throws Exception {
        when(userService.register(any())).thenThrow(new DuplicateResourceException("Email is already registered"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Rishabh",
                                  "email": "rishabh@example.com",
                                  "password": "SecureP@ss123"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void login_invalidCredentials_returns401() throws Exception {
        when(userService.login(any())).thenThrow(new InvalidCredentialsException("Invalid email or password"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "rishabh@example.com",
                                  "password": "WrongPassword"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void getCurrentUser_unauthenticated_returns401Json() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.path").value("/api/users/me"));
    }

    @Test
    void getCurrentUser_validJwt_returns200Profile() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = jwtTokenService.generateToken(userId);
        when(userService.getCurrentUser(userId)).thenReturn(new UserProfileResponse(
                userId, "Rishabh", "rishabh@example.com",
                LocalDateTime.of(2026, 11, 28, 12, 0),
                LocalDateTime.of(2026, 11, 28, 12, 0)));

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId.toString()))
                .andExpect(jsonPath("$.fullName").value("Rishabh"));
    }

    @Test
    void getCurrentUser_tamperedJwt_returns401Json() throws Exception {
        String token = jwtTokenService.generateToken(UUID.randomUUID()) + "tamper";

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void updateCurrentUser_validJwt_returns200() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = jwtTokenService.generateToken(userId);
        when(userService.updateCurrentUser(eq(userId), any())).thenReturn(new UserProfileResponse(
                userId, "Updated Name", "rishabh@example.com",
                LocalDateTime.of(2026, 11, 28, 12, 0),
                LocalDateTime.of(2026, 11, 28, 12, 30)));

        mockMvc.perform(put("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Updated Name"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Updated Name"));
    }

    @Test
    void getPublicUser_invalidUuid_returns400() throws Exception {
        String token = jwtTokenService.generateToken(UUID.randomUUID());

        mockMvc.perform(get("/api/users/not-a-uuid")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void getPublicUser_missingUser_returns404() throws Exception {
        UUID missingId = UUID.randomUUID();
        String token = jwtTokenService.generateToken(UUID.randomUUID());
        when(userService.getPublicUser(missingId)).thenThrow(new ResourceNotFoundException("User not found"));

        mockMvc.perform(get("/api/users/" + missingId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void getPublicUser_validJwt_returnsLimitedPublicFieldsOnly() throws Exception {
        UUID targetId = UUID.randomUUID();
        String token = jwtTokenService.generateToken(UUID.randomUUID());
        when(userService.getPublicUser(targetId))
                .thenReturn(new PublicUserResponse(targetId, "Rishabh"));

        mockMvc.perform(get("/api/users/" + targetId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(targetId.toString()))
                .andExpect(jsonPath("$.fullName").value("Rishabh"))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.createdAt").doesNotExist());
    }
}
