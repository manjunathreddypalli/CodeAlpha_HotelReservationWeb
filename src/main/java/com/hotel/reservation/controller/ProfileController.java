package com.hotel.reservation.controller;

import com.hotel.reservation.dto.AuthDtos.ProfileUpdateRequest;
import com.hotel.reservation.dto.AuthDtos.UserSessionDto;
import com.hotel.reservation.model.UserAccount;
import com.hotel.reservation.security.AuthenticatedUserPrincipal;
import com.hotel.reservation.service.AuthService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;

@RestController
@RequestMapping("/api/profile")
public class ProfileController {
    private final AuthService authService;

    public ProfileController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping
    public UserSessionDto getProfile(@AuthenticationPrincipal AuthenticatedUserPrincipal principal) throws SQLException {
        UserAccount account = authService.getById(principal.getUserId());
        return new UserSessionDto(
                true,
                account.getUserId(),
                account.getFullName(),
                account.getEmail(),
                account.getPhone(),
                account.getRoleName(),
                account.isMustChangePassword()
        );
    }

    @PutMapping
    public UserSessionDto updateProfile(@AuthenticationPrincipal AuthenticatedUserPrincipal principal,
                                        @RequestBody ProfileUpdateRequest request) throws SQLException {
        UserAccount updated = authService.updateProfile(
                principal.getUserId(), request.fullName(), request.email(), request.phone());
        return new UserSessionDto(
                true,
                updated.getUserId(),
                updated.getFullName(),
                updated.getEmail(),
                updated.getPhone(),
                updated.getRoleName(),
                updated.isMustChangePassword()
        );
    }
}
