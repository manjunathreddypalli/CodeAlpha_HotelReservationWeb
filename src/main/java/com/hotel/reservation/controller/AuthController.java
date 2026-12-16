package com.hotel.reservation.controller;

import com.hotel.reservation.dto.AuthDtos.ChangePasswordRequest;
import com.hotel.reservation.dto.AuthDtos.LoginRequest;
import com.hotel.reservation.dto.AuthDtos.RegisterRequest;
import com.hotel.reservation.dto.AuthDtos.ResetPasswordRequest;
import com.hotel.reservation.dto.AuthDtos.UserSessionDto;
import com.hotel.reservation.model.UserAccount;
import com.hotel.reservation.security.AuthenticatedUserPrincipal;
import com.hotel.reservation.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private static final int REMEMBER_ME_SECONDS = 7 * 24 * 3600;
    private static final int DEFAULT_SESSION_SECONDS = 2 * 3600;

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<UserSessionDto> register(@RequestBody RegisterRequest request,
                                                   HttpServletRequest httpRequest,
                                                   HttpServletResponse httpResponse) throws SQLException {
        UserAccount created = authService.registerCustomer(
                request.fullName(),
                request.email(),
                request.phone(),
                request.password(),
                request.confirmPassword()
        );
        establishSession(created, false, httpRequest, httpResponse);
        return ResponseEntity.status(HttpStatus.CREATED).body(toSessionDto(created));
    }

    @PostMapping("/login")
    public UserSessionDto login(@RequestBody LoginRequest request,
                                HttpServletRequest httpRequest,
                                HttpServletResponse httpResponse) throws SQLException {
        UserAccount user = authService.authenticate(request.identifier(), request.password());
        establishSession(user, request.rememberMe(), httpRequest, httpResponse);
        return toSessionDto(user);
    }

    @PostMapping("/reset-password")
    public Map<String, String> resetPassword(@RequestBody ResetPasswordRequest request) throws SQLException {
        authService.resetCustomerPassword(
                request.email(), request.phone(), request.newPassword(), request.confirmPassword());
        return Map.of("message", "Password reset successful. You may now sign in with your new password.");
    }

    @PostMapping("/change-password")
    public UserSessionDto changePassword(@AuthenticationPrincipal AuthenticatedUserPrincipal principal,
                                         @RequestBody ChangePasswordRequest request) throws SQLException {
        UserAccount updated = authService.changePassword(
                principal.getUserId(), request.currentPassword(), request.newPassword());
        return toSessionDto(updated);
    }

    @GetMapping("/me")
    public UserSessionDto currentUser(@AuthenticationPrincipal AuthenticatedUserPrincipal principal) throws SQLException {
        if (principal == null) {
            return UserSessionDto.unauthenticated();
        }
        UserAccount account = authService.getById(principal.getUserId());
        return account == null ? UserSessionDto.unauthenticated() : toSessionDto(account);
    }

    @PostMapping("/logout")
    public Map<String, String> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        return Map.of("message", "Logged out successfully.");
    }

    private void establishSession(UserAccount account, boolean rememberMe,
                                  HttpServletRequest request, HttpServletResponse response) {
        AuthenticatedUserPrincipal principal = new AuthenticatedUserPrincipal(account);
        Authentication authentication = new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        HttpSession session = request.getSession(true);
        session.setMaxInactiveInterval(rememberMe ? REMEMBER_ME_SECONDS : DEFAULT_SESSION_SECONDS);
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);
    }

    private UserSessionDto toSessionDto(UserAccount account) {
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
}
