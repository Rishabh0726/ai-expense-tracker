package com.expensetracker.userservice.service;

import com.expensetracker.userservice.dto.AuthResponse;
import com.expensetracker.userservice.dto.LoginRequest;
import com.expensetracker.userservice.dto.PublicUserResponse;
import com.expensetracker.userservice.dto.RegisterRequest;
import com.expensetracker.userservice.dto.RegisterResponse;
import com.expensetracker.userservice.dto.UpdateProfileRequest;
import com.expensetracker.userservice.dto.UserProfileResponse;
import java.util.UUID;

public interface UserService {

    RegisterResponse register(RegisterRequest request);

    AuthResponse login(LoginRequest request);

    UserProfileResponse getCurrentUser(UUID userId);

    UserProfileResponse updateCurrentUser(UUID userId, UpdateProfileRequest request);

    PublicUserResponse getPublicUser(UUID userId);
}
