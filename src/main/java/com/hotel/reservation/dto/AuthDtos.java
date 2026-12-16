package com.hotel.reservation.dto;

public final class AuthDtos {
    private AuthDtos() {
    }

    public record RegisterRequest(
            String fullName,
            String email,
            String phone,
            String password,
            String confirmPassword
    ) {
    }

    public record LoginRequest(
            String identifier,
            String password,
            boolean rememberMe
    ) {
    }

    public record ResetPasswordRequest(
            String email,
            String phone,
            String newPassword,
            String confirmPassword
    ) {
    }

    public record ChangePasswordRequest(
            String currentPassword,
            String newPassword
    ) {
    }

    public record ProfileUpdateRequest(
            String fullName,
            String email,
            String phone
    ) {
    }

    public record UserSessionDto(
            boolean authenticated,
            int userId,
            String fullName,
            String email,
            String phone,
            String role,
            boolean mustChangePassword
    ) {
        public static UserSessionDto unauthenticated() {
            return new UserSessionDto(false, 0, null, null, null, null, false);
        }
    }
}
