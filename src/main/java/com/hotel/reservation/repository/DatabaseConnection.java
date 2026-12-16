package com.hotel.reservation.repository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Manages SQLite JDBC connections, preserves existing tables/records, runs safe migrations,
 * and initializes authentication/OTP tables and the initial administrator account securely.
 */
@Component
public class DatabaseConnection {
    private static final DateTimeFormatter TS_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final String dbUrl;
    private final PasswordEncoder passwordEncoder;
    private final String initialAdminEmail;
    private final String initialAdminTempPassword;

    public DatabaseConnection(
            @Value("${app.database.path:data/hotel_reservation_web.db}") String dbPath,
            PasswordEncoder passwordEncoder,
            @Value("${app.admin.email:admin@grandhorizon.com}") String initialAdminEmail,
            @Value("${app.admin.temp-password:GHAdmin@2026!}") String initialAdminTempPassword) {
        ensureParentDirectory(dbPath);
        this.dbUrl = "jdbc:sqlite:" + dbPath;
        this.passwordEncoder = passwordEncoder;
        this.initialAdminEmail = initialAdminEmail;
        this.initialAdminTempPassword = initialAdminTempPassword;
    }

    private void ensureParentDirectory(String dbPath) {
        if (dbPath == null || dbPath.startsWith(":memory:")) {
            return;
        }
        File dbFile = new File(dbPath);
        File parent = dbFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
    }

    public Connection getConnection() throws SQLException {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new SQLException("SQLite JDBC driver not found in classpath.", e);
        }
        Connection conn = DriverManager.getConnection(dbUrl);
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA foreign_keys = ON;");
            stmt.execute("PRAGMA busy_timeout = 5000;");
        }
        return conn;
    }

    public synchronized void initializeDatabase() throws SQLException {
        String createRolesTable = """
                CREATE TABLE IF NOT EXISTS roles (
                    role_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL UNIQUE
                );
                """;

        String createUsersTable = """
                CREATE TABLE IF NOT EXISTS users (
                    user_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    full_name TEXT NOT NULL,
                    email TEXT UNIQUE,
                    phone TEXT UNIQUE,
                    password_hash TEXT NOT NULL,
                    role_id INTEGER NOT NULL,
                    verified INTEGER NOT NULL DEFAULT 1,
                    must_change_password INTEGER NOT NULL DEFAULT 0,
                    failed_login_attempts INTEGER NOT NULL DEFAULT 0,
                    locked_until TEXT,
                    created_at TEXT NOT NULL,
                    CHECK (email IS NOT NULL OR phone IS NOT NULL),
                    FOREIGN KEY (role_id) REFERENCES roles(role_id)
                );
                """;

        String createRoomsTable = """
                CREATE TABLE IF NOT EXISTS rooms (
                    room_number TEXT PRIMARY KEY,
                    category TEXT NOT NULL,
                    floor INTEGER NOT NULL,
                    price_per_night REAL NOT NULL,
                    description TEXT NOT NULL,
                    facilities TEXT NOT NULL,
                    is_available INTEGER NOT NULL DEFAULT 1,
                    maintenance_blocked INTEGER NOT NULL DEFAULT 0
                );
                """;

        String createCustomersTable = """
                CREATE TABLE IF NOT EXISTS customers (
                    customer_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    phone TEXT NOT NULL,
                    email TEXT NOT NULL
                );
                """;

        String createReservationsTable = """
                CREATE TABLE IF NOT EXISTS reservations (
                    booking_id TEXT PRIMARY KEY,
                    customer_id INTEGER NOT NULL,
                    room_number TEXT NOT NULL,
                    check_in_date TEXT NOT NULL,
                    check_out_date TEXT NOT NULL,
                    number_of_nights INTEGER NOT NULL,
                    total_amount REAL NOT NULL,
                    booking_status TEXT NOT NULL,
                    payment_status TEXT NOT NULL,
                    payment_method TEXT NOT NULL,
                    created_at TEXT NOT NULL,
                    user_id INTEGER,
                    FOREIGN KEY (customer_id) REFERENCES customers(customer_id),
                    FOREIGN KEY (room_number) REFERENCES rooms(room_number),
                    FOREIGN KEY (user_id) REFERENCES users(user_id)
                );
                """;

        String createPaymentsTable = """
                CREATE TABLE IF NOT EXISTS payments (
                    payment_id TEXT PRIMARY KEY,
                    booking_id TEXT NOT NULL,
                    amount REAL NOT NULL,
                    payment_method TEXT NOT NULL,
                    payment_details TEXT NOT NULL,
                    status TEXT NOT NULL,
                    transaction_date TEXT NOT NULL,
                    FOREIGN KEY (booking_id) REFERENCES reservations(booking_id)
                );
                """;

        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA journal_mode = WAL;");
            stmt.execute(createRolesTable);
            stmt.execute(createUsersTable);
            stmt.execute(createRoomsTable);
            stmt.execute(createCustomersTable);
            stmt.execute(createReservationsTable);
            stmt.execute(createPaymentsTable);

            addColumnIfMissing(conn, "rooms", "maintenance_blocked", "INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing(conn, "reservations", "user_id", "INTEGER REFERENCES users(user_id)");

            seedRoles(conn);
            seedSampleRooms(conn);
            seedInitialAdmin(conn);
            repairLegacyCustomerVerification(conn);
        }
    }

    private void repairLegacyCustomerVerification(Connection conn) throws SQLException {
        // Since OTP verification was removed, ensure any previously created unverified customers can sign in
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("UPDATE users SET verified = 1 WHERE verified = 0;");
        }
    }

    private void addColumnIfMissing(Connection conn, String table, String column, String definition) throws SQLException {
        boolean exists = false;
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA table_info(" + table + ");")) {
            while (rs.next()) {
                if (column.equalsIgnoreCase(rs.getString("name"))) {
                    exists = true;
                    break;
                }
            }
        }
        if (!exists) {
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition + ";");
            }
        }
    }

    private void seedRoles(Connection conn) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT OR IGNORE INTO roles (name) VALUES (?)")) {
            ps.setString(1, "ROLE_CUSTOMER");
            ps.executeUpdate();
            ps.setString(1, "ROLE_ADMIN");
            ps.executeUpdate();
        }
    }

    private void seedInitialAdmin(Connection conn) throws SQLException {
        String findAdminSql = """
                SELECT u.user_id, u.email, u.password_hash, u.must_change_password
                FROM users u
                JOIN roles r ON u.role_id = r.role_id
                WHERE r.name = 'ROLE_ADMIN'
                LIMIT 1
                """;
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(findAdminSql)) {
            if (rs.next()) {
                int adminId = rs.getInt("user_id");
                String hash = rs.getString("password_hash");
                boolean mustChange = rs.getInt("must_change_password") == 1;
                boolean validBcrypt = hash != null && (hash.startsWith("$2a$") || hash.startsWith("$2b$") || hash.startsWith("$2y$"));

                // Ensure admin is verified and unlocked on startup; repair hash if corrupted or temp password mismatch
                if (!validBcrypt || (mustChange && !passwordEncoder.matches(initialAdminTempPassword, hash))) {
                    try (PreparedStatement psFix = conn.prepareStatement(
                            "UPDATE users SET password_hash = ?, verified = 1, failed_login_attempts = 0, locked_until = NULL WHERE user_id = ?")) {
                        psFix.setString(1, passwordEncoder.encode(initialAdminTempPassword));
                        psFix.setInt(2, adminId);
                        psFix.executeUpdate();
                    }
                } else {
                    try (PreparedStatement psUnlock = conn.prepareStatement(
                            "UPDATE users SET verified = 1, failed_login_attempts = 0, locked_until = NULL WHERE user_id = ?")) {
                        psUnlock.setInt(1, adminId);
                        psUnlock.executeUpdate();
                    }
                }
                return;
            }
        }

        int adminRoleId;
        try (PreparedStatement ps = conn.prepareStatement("SELECT role_id FROM roles WHERE name = 'ROLE_ADMIN'");
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                throw new SQLException("ROLE_ADMIN not initialized.");
            }
            adminRoleId = rs.getInt(1);
        }

        String insertAdminSql = """
                INSERT INTO users (
                    full_name, email, phone, password_hash, role_id,
                    verified, must_change_password, failed_login_attempts, created_at
                ) VALUES (?, ?, NULL, ?, ?, 1, 1, 0, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(insertAdminSql)) {
            ps.setString(1, "Grand Horizon Administrator");
            ps.setString(2, initialAdminEmail.trim().toLowerCase());
            ps.setString(3, passwordEncoder.encode(initialAdminTempPassword));
            ps.setInt(4, adminRoleId);
            ps.setString(5, LocalDateTime.now().format(TS_FORMAT));
            ps.executeUpdate();
        }
    }

    private void seedSampleRooms(Connection conn) throws SQLException {
        String countQuery = "SELECT COUNT(*) FROM rooms";
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(countQuery)) {
            if (rs.next() && rs.getInt(1) > 0) {
                return;
            }
        }

        String insertRoomSql = """
                INSERT INTO rooms (room_number, category, floor, price_per_night, description, facilities, is_available, maintenance_blocked)
                VALUES (?, ?, ?, ?, ?, ?, 1, 0);
                """;

        Object[][] sampleRooms = {
                {"101", "Standard Room", 1, 2500.0,
                        "Cozy garden-facing room ideal for solo travelers or couples.",
                        "King Bed, Free Wi-Fi, AC, Television, Work Desk, Attached Bathroom, Breakfast Included"},
                {"102", "Standard Room", 1, 2500.0,
                        "Quiet courtyard standard room with modern essential comforts.",
                        "King Bed, Free Wi-Fi, AC, Television, Work Desk, Attached Bathroom, Breakfast Included"},
                {"103", "Standard Room", 1, 2500.0,
                        "Bright standard room near lobby with ergonomic workspace.",
                        "King Bed, Free Wi-Fi, AC, Television, Work Desk, Attached Bathroom, Breakfast Included"},
                {"104", "Standard Room", 1, 2700.0,
                        "Corner standard room offering extra natural light and seating.",
                        "King Bed, Free Wi-Fi, AC, Television, Work Desk, Attached Bathroom, Breakfast Included"},

                {"201", "Deluxe Room", 2, 4500.0,
                        "Spacious deluxe room with private balcony and city skyline view.",
                        "Premium King Bed, Sofa, Balcony, Smart TV, Rain Shower, Mini Bar, Breakfast & Dinner"},
                {"202", "Deluxe Room", 2, 4500.0,
                        "Contemporary deluxe room featuring luxury bedding and rain shower.",
                        "Premium King Bed, Sofa, Balcony, Smart TV, Premium Bathroom, Mini Bar, Breakfast & Dinner"},
                {"203", "Deluxe Room", 2, 4800.0,
                        "Pool-view deluxe room with lounge sofa and curated refreshments.",
                        "Premium King Bed, Sofa, Pool View Balcony, Smart TV, Premium Bathroom, Breakfast & Dinner"},
                {"204", "Deluxe Room", 2, 4800.0,
                        "Executive deluxe room designed for business and leisure stays.",
                        "Premium King Bed, Sofa, Balcony, Smart TV, Work Desk, Premium Bathroom, Breakfast & Dinner"},

                {"301", "Executive Suite", 3, 8000.0,
                        "Presidential-style suite with separate bedroom, living room, and luxury jacuzzi bath.",
                        "Separate Bedroom, Living Room, Large Windows, Luxury Bathroom, Jacuzzi, 65-inch Smart TV, All Meals"},
                {"302", "Executive Suite", 3, 8000.0,
                        "Panoramic top-floor suite with dining area and butler service.",
                        "Separate Bedroom, Living Room, Large Windows, Luxury Bathroom, Airport Transfer, All Meals"},
                {"303", "Executive Suite", 3, 8500.0,
                        "Royal terrace suite offering expansive views and private bar counter.",
                        "Separate Bedroom, Living Room, Large Windows, Luxury Bathroom, Jacuzzi, Espresso Bar, All Meals"},
                {"304", "Executive Suite", 3, 9000.0,
                        "Signature grand suite tailored for families and VIP guests.",
                        "Separate Bedroom, Living Room, Large Windows, Luxury Bathroom, Jacuzzi, VIP Check-in, All Meals"}
        };

        try (PreparedStatement ps = conn.prepareStatement(insertRoomSql)) {
            for (Object[] room : sampleRooms) {
                ps.setString(1, (String) room[0]);
                ps.setString(2, (String) room[1]);
                ps.setInt(3, (Integer) room[2]);
                ps.setDouble(4, (Double) room[3]);
                ps.setString(5, (String) room[4]);
                ps.setString(6, (String) room[5]);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }
}
