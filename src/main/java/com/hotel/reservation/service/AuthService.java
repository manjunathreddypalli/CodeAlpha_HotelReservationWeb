package com.hotel.reservation.service;

import com.hotel.reservation.model.UserAccount;
import com.hotel.reservation.repository.AuthRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.regex.Pattern;

/**
 * Handles unified customer/admin authentication, direct customer registration,
 * password resets, login attempt rate limiting, and profile updates.
 */
@Service
public class AuthService {
    public static final int MAX_LOGIN_ATTEMPTS = 5;
    public static final int LOCK_MINUTES = 5;

    private static final Pattern NAME_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z .'-]{1,79}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^(\\+?\\d{1,3}[- ]?)?\\d{10}$");
    private static final DateTimeFormatter TS_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AuthRepository authRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthService(AuthRepository authRepository, PasswordEncoder passwordEncoder) {
        this.authRepository = authRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public UserAccount registerCustomer(String fullName, String email, String phone,
                                        String password, String confirmPassword) throws SQLException {
        validateFullName(fullName);

        if (email == null || email.isBlank() || !EMAIL_PATTERN.matcher(email.trim()).matches()) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
        if (phone == null || phone.isBlank() || !PHONE_PATTERN.matcher(phone.trim().replaceAll("\\s+", "")).matches()) {
            throw new IllegalArgumentException("Enter a valid 10-digit phone number.");
        }

        validatePasswordStrength(password);
        if (confirmPassword == null || !password.equals(confirmPassword)) {
            throw new IllegalArgumentException("Password and Confirm Password do not match.");
        }

        String cleanEmail = email.trim().toLowerCase();
        String cleanPhone = AuthRepository.normalizePhone(phone);

        if (authRepository.existsByEmail(cleanEmail, null)) {
            throw new IllegalStateException("An account with this email address is already registered. Please sign in.");
        }
        if (authRepository.existsByPhone(cleanPhone, null)) {
            throw new IllegalStateException("An account with this phone number is already registered. Please sign in.");
        }

        UserAccount newUser = new UserAccount(
                0,
                fullName.trim(),
                cleanEmail,
                cleanPhone,
                passwordEncoder.encode(password),
                "ROLE_CUSTOMER",
                true,
                false,
                0,
                null,
                LocalDateTime.now().format(TS_FORMAT)
        );
        // Role is strictly assigned as ROLE_CUSTOMER by the backend
        return authRepository.createUser(newUser, "ROLE_CUSTOMER");
    }

    public UserAccount authenticate(String identifier, String rawPassword) throws SQLException {
        if (identifier == null || identifier.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            throw new IllegalArgumentException("Email/phone and password are required.");
        }

        UserAccount user = authRepository.findByEmailOrPhone(identifier.trim());
        if (user == null) {
            throw new IllegalArgumentException("Invalid email/phone or password.");
        }

        if (user.getLockedUntil() != null) {
            LocalDateTime lockedUntil = LocalDateTime.parse(user.getLockedUntil(), TS_FORMAT);
            if (LocalDateTime.now().isBefore(lockedUntil)) {
                throw new IllegalStateException("Account temporarily locked due to repeated failed attempts. Try again after " + user.getLockedUntil() + ".");
            }
            authRepository.resetFailedLogin(user.getUserId());
            user.setFailedLoginAttempts(0);
            user.setLockedUntil(null);
        }

        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            int nextAttempts = user.getFailedLoginAttempts() + 1;
            String lockTime = nextAttempts >= MAX_LOGIN_ATTEMPTS
                    ? LocalDateTime.now().plusMinutes(LOCK_MINUTES).format(TS_FORMAT)
                    : null;
            authRepository.recordFailedLogin(user.getUserId(), nextAttempts, lockTime);
            if (lockTime != null) {
                throw new IllegalStateException("Too many failed login attempts. Account locked for " + LOCK_MINUTES + " minutes.");
            }
            throw new IllegalArgumentException("Invalid email/phone or password.");
        }

        if (!user.isVerified()) {
            throw new IllegalStateException("This account is currently disabled.");
        }

        authRepository.resetFailedLogin(user.getUserId());
        return user;
    }

    public void resetCustomerPassword(String email, String phone,
                                      String newPassword, String confirmPassword) throws SQLException {
        if (email == null || email.isBlank() || phone == null || phone.isBlank()) {
            throw new IllegalArgumentException("Registered email address and phone number are required.");
        }
        validatePasswordStrength(newPassword);
        if (confirmPassword == null || !newPassword.equals(confirmPassword)) {
            throw new IllegalArgumentException("New password and confirm password do not match.");
        }

        UserAccount user = authRepository.findByEmailOrPhone(email.trim().toLowerCase());
        if (user == null || "ROLE_ADMIN".equalsIgnoreCase(user.getRoleName())) {
            throw new IllegalArgumentException("No matching customer account found for the provided email and phone.");
        }

        String normalizedPhone = AuthRepository.normalizePhone(phone);
        if (user.getPhone() == null || !user.getPhone().equals(normalizedPhone)) {
            throw new IllegalArgumentException("No matching customer account found for the provided email and phone.");
        }

        authRepository.updatePassword(user.getUserId(), passwordEncoder.encode(newPassword), true);
    }

    public UserAccount changePassword(int userId, String currentPassword, String newPassword) throws SQLException {
        if (currentPassword == null || currentPassword.isBlank()) {
            throw new IllegalArgumentException("Current password is required.");
        }
        validatePasswordStrength(newPassword);
        if (currentPassword.equals(newPassword)) {
            throw new IllegalArgumentException("New password must be different from your current/temporary password.");
        }

        UserAccount user = authRepository.findById(userId);
        if (user == null) {
            throw new NoSuchElementException("User account not found.");
        }
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("Current password is incorrect.");
        }

        authRepository.updatePassword(userId, passwordEncoder.encode(newPassword), true);
        return authRepository.findById(userId);
    }

    public UserAccount updateProfile(int userId, String fullName, String email, String phone) throws SQLException {
        validateFullName(fullName);
        String cleanEmail = (email == null || email.isBlank()) ? null : email.trim().toLowerCase();
        String cleanPhone = (phone == null || phone.isBlank()) ? null : AuthRepository.normalizePhone(phone);
        if (cleanEmail == null && cleanPhone == null) {
            throw new IllegalArgumentException("At least one contact method (email or phone) is required.");
        }
        if (cleanEmail != null && !EMAIL_PATTERN.matcher(cleanEmail).matches()) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
        if (phone != null && !phone.isBlank() && !PHONE_PATTERN.matcher(phone.trim().replaceAll("\\s+", "")).matches()) {
            throw new IllegalArgumentException("Enter a valid 10-digit phone number.");
        }
        if (cleanEmail != null && authRepository.existsByEmail(cleanEmail, userId)) {
            throw new IllegalStateException("That email address is already linked to another account.");
        }
        if (cleanPhone != null && authRepository.existsByPhone(cleanPhone, userId)) {
            throw new IllegalStateException("That phone number is already linked to another account.");
        }

        authRepository.updateProfile(userId, fullName, cleanEmail, cleanPhone);
        return authRepository.findById(userId);
    }

    public UserAccount provisionAdmin(String fullName, String email, String tempPassword) throws SQLException {
        validateFullName(fullName);
        validatePasswordStrength(tempPassword);
        if (email == null || !EMAIL_PATTERN.matcher(email.trim()).matches()) {
            throw new IllegalArgumentException("Valid email address is required for administrator provisioning.");
        }
        String cleanEmail = email.trim().toLowerCase();
        if (authRepository.existsByEmail(cleanEmail, null)) {
            throw new IllegalStateException("An account with email " + cleanEmail + " already exists.");
        }
        UserAccount admin = new UserAccount(
                0,
                fullName.trim(),
                cleanEmail,
                null,
                passwordEncoder.encode(tempPassword),
                "ROLE_ADMIN",
                true,
                true,
                0,
                null,
                LocalDateTime.now().format(TS_FORMAT)
        );
        return authRepository.createUser(admin, "ROLE_ADMIN");
    }

    public UserAccount getById(int userId) throws SQLException {
        return authRepository.findById(userId);
    }

    public List<Map<String, Object>> getAllCustomerSummaries() throws SQLException {
        return authRepository.getCustomerSummaries();
    }

    private void validateFullName(String fullName) {
        if (fullName == null || fullName.isBlank() || !NAME_PATTERN.matcher(fullName.trim()).matches()) {
            throw new IllegalArgumentException("Enter a valid full name (letters and spaces only, min 2 characters).");
        }
    }

    private void validatePasswordStrength(String password) {
        if (password == null || password.length() < 6) {
            throw new IllegalArgumentException("Password must be at least 6 characters long.");
        }
    }
}
