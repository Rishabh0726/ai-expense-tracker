package com.expensetracker.userservice.mapper;

import com.expensetracker.userservice.dto.PublicUserResponse;
import com.expensetracker.userservice.dto.RegisterResponse;
import com.expensetracker.userservice.dto.UserProfileResponse;
import com.expensetracker.userservice.entity.User;
import org.springframework.stereotype.Component;

@Component
public class UserMapper {

    public RegisterResponse toRegisterResponse(User user) {
        return new RegisterResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getCreatedAt()
        );
    }

    public UserProfileResponse toProfileResponse(User user) {
        return new UserProfileResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }

    public PublicUserResponse toPublicResponse(User user) {
        return new PublicUserResponse(
                user.getId(),
                user.getFullName()
        );
    }
}
