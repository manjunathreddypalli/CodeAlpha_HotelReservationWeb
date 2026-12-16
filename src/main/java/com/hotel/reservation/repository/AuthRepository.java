package com.hotel.reservation.repository;

import com.hotel.reservation.model.UserAccount;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Handles SQLite persistence for users, roles, and customer summaries.
 */
@Repository
public class AuthRepository {
    private final DatabaseConnection dbConnection;

    public AuthRepository(DatabaseConnection dbConnection) {
        this.dbConnection = dbConnection;
    }

    public UserAccount findByEmailOrPhone(String identifier) throws SQLException {
        if (identifier == null || identifier.isBlank()) {
            return null;
        }
        String trimmed = identifier.trim();
        String lowerEmail = trimmed.toLowerCase();
        String normalizedPhone = trimmed.contains("@") ? "__NO_PHONE__" : normalizePhone(trimmed);
        if (normalizedPhone.isEmpty()) {
            normalizedPhone = "__NO_PHONE__";
        }

        String sql = """
                SELECT u.user_id, u.full_name, u.email, u.phone, u.password_hash,
                       r.name AS role_name, u.verified, u.must_change_password,
                       u.failed_login_attempts, u.locked_until, u.created_at
                FROM users u
                JOIN roles r ON u.role_id = r.role_id
                WHERE LOWER(u.email) = ? OR u.phone = ?
                """;
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, lowerEmail);
            ps.setString(2, normalizedPhone);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapUser(rs);
                }
            }
        }
        return null;
    }

    public UserAccount findById(int userId) throws SQLException {
        String sql = """
                SELECT u.user_id, u.full_name, u.email, u.phone, u.password_hash,
                       r.name AS role_name, u.verified, u.must_change_password,
                       u.failed_login_attempts, u.locked_until, u.created_at
                FROM users u
                JOIN roles r ON u.role_id = r.role_id
                WHERE u.user_id = ?
                """;
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapUser(rs);
                }
            }
        }
        return null;
    }

    public boolean existsByEmail(String email, Integer excludeUserId) throws SQLException {
        if (email == null || email.isBlank()) {
            return false;
        }
        String sql = excludeUserId == null
                ? "SELECT 1 FROM users WHERE LOWER(email) = ?"
                : "SELECT 1 FROM users WHERE LOWER(email) = ? AND user_id <> ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email.trim().toLowerCase());
            if (excludeUserId != null) {
                ps.setInt(2, excludeUserId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public boolean existsByPhone(String phone, Integer excludeUserId) throws SQLException {
        if (phone == null || phone.isBlank()) {
            return false;
        }
        String normalized = normalizePhone(phone);
        String sql = excludeUserId == null
                ? "SELECT 1 FROM users WHERE phone = ?"
                : "SELECT 1 FROM users WHERE phone = ? AND user_id <> ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, normalized);
            if (excludeUserId != null) {
                ps.setInt(2, excludeUserId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public synchronized UserAccount createUser(UserAccount user, String roleName) throws SQLException {
        try (Connection conn = dbConnection.getConnection()) {
            int roleId;
            try (PreparedStatement psRole = conn.prepareStatement("SELECT role_id FROM roles WHERE name = ?")) {
                psRole.setString(1, roleName);
                try (ResultSet rs = psRole.executeQuery()) {
                    if (!rs.next()) {
                        throw new SQLException("Role not found: " + roleName);
                    }
                    roleId = rs.getInt(1);
                }
            }

            String sql = """
                    INSERT INTO users (
                        full_name, email, phone, password_hash, role_id,
                        verified, must_change_password, failed_login_attempts, locked_until, created_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, 0, NULL, ?)
                    """;
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, user.getFullName());
                ps.setString(2, user.getEmail() == null || user.getEmail().isBlank() ? null : user.getEmail().trim().toLowerCase());
                ps.setString(3, user.getPhone() == null || user.getPhone().isBlank() ? null : normalizePhone(user.getPhone()));
                ps.setString(4, user.getPasswordHash());
                ps.setInt(5, roleId);
                ps.setInt(6, user.isVerified() ? 1 : 0);
                ps.setInt(7, user.isMustChangePassword() ? 1 : 0);
                ps.setString(8, user.getCreatedAt());
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        user.setUserId(keys.getInt(1));
                    }
                }
            }
            user.setRoleName(roleName);
            return user;
        }
    }

    public synchronized void updatePassword(int userId, String newPasswordHash, boolean clearMustChange) throws SQLException {
        String sql = clearMustChange
                ? "UPDATE users SET password_hash = ?, must_change_password = 0, failed_login_attempts = 0, locked_until = NULL WHERE user_id = ?"
                : "UPDATE users SET password_hash = ?, failed_login_attempts = 0, locked_until = NULL WHERE user_id = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newPasswordHash);
            ps.setInt(2, userId);
            ps.executeUpdate();
        }
    }

    public synchronized void updateProfile(int userId, String fullName, String email, String phone) throws SQLException {
        String sql = "UPDATE users SET full_name = ?, email = ?, phone = ? WHERE user_id = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, fullName.trim());
            ps.setString(2, email == null || email.isBlank() ? null : email.trim().toLowerCase());
            ps.setString(3, phone == null || phone.isBlank() ? null : normalizePhone(phone));
            ps.setInt(4, userId);
            ps.executeUpdate();
        }
    }

    public synchronized void recordFailedLogin(int userId, int attempts, String lockedUntil) throws SQLException {
        String sql = "UPDATE users SET failed_login_attempts = ?, locked_until = ? WHERE user_id = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, attempts);
            ps.setString(2, lockedUntil);
            ps.setInt(3, userId);
            ps.executeUpdate();
        }
    }

    public synchronized void resetFailedLogin(int userId) throws SQLException {
        String sql = "UPDATE users SET failed_login_attempts = 0, locked_until = NULL WHERE user_id = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.executeUpdate();
        }
    }

    public int countCustomers() throws SQLException {
        String sql = """
                SELECT COUNT(*) FROM users u
                JOIN roles r ON u.role_id = r.role_id
                WHERE r.name = 'ROLE_CUSTOMER'
                """;
        try (Connection conn = dbConnection.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    public List<Map<String, Object>> getCustomerSummaries() throws SQLException {
        String sql = """
                SELECT u.user_id, u.full_name, u.email, u.phone, u.verified, u.created_at,
                       COUNT(res.booking_id) AS booking_count,
                       COALESCE(SUM(CASE WHEN res.booking_status = 'CONFIRMED' THEN res.total_amount ELSE 0 END), 0) AS total_spent
                FROM users u
                JOIN roles r ON u.role_id = r.role_id
                LEFT JOIN reservations res ON res.user_id = u.user_id
                WHERE r.name = 'ROLE_CUSTOMER'
                GROUP BY u.user_id, u.full_name, u.email, u.phone, u.verified, u.created_at
                ORDER BY u.user_id DESC
                """;
        List<Map<String, Object>> list = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("userId", rs.getInt("user_id"));
                row.put("fullName", rs.getString("full_name"));
                row.put("email", rs.getString("email"));
                row.put("phone", rs.getString("phone"));
                row.put("verified", rs.getInt("verified") == 1);
                row.put("createdAt", rs.getString("created_at"));
                row.put("bookingCount", rs.getInt("booking_count"));
                row.put("totalSpent", rs.getDouble("total_spent"));
                list.add(row);
            }
        }
        return list;
    }

    public static String normalizePhone(String phone) {
        if (phone == null) {
            return "";
        }
        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.length() > 10 && digits.startsWith("91")) {
            digits = digits.substring(digits.length() - 10);
        }
        return digits;
    }

    private UserAccount mapUser(ResultSet rs) throws SQLException {
        return new UserAccount(
                rs.getInt("user_id"),
                rs.getString("full_name"),
                rs.getString("email"),
                rs.getString("phone"),
                rs.getString("password_hash"),
                rs.getString("role_name"),
                rs.getInt("verified") == 1,
                rs.getInt("must_change_password") == 1,
                rs.getInt("failed_login_attempts"),
                rs.getString("locked_until"),
                rs.getString("created_at")
        );
    }
}
