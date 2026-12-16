package com.hotel.reservation.repository;

import com.hotel.reservation.model.Customer;
import com.hotel.reservation.model.Payment;
import com.hotel.reservation.model.Reservation;
import com.hotel.reservation.model.Room;
import com.hotel.reservation.model.RoomFactory;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Spring repository executing SQLite CRUD operations for rooms, reservations, payments, and reports.
 */
@Repository
public class HotelRepository {
    private final DatabaseConnection dbConnection;

    public HotelRepository(DatabaseConnection dbConnection) {
        this.dbConnection = dbConnection;
    }

    public List<Room> getAllRooms() throws SQLException {
        String sql = "SELECT room_number, category, floor, price_per_night, description, facilities, is_available, maintenance_blocked "
                + "FROM rooms ORDER BY room_number ASC";
        List<Room> rooms = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                rooms.add(mapRoom(rs));
            }
        }
        return rooms;
    }

    public Room getRoomByNumber(String roomNumber) throws SQLException {
        String sql = "SELECT room_number, category, floor, price_per_night, description, facilities, is_available, maintenance_blocked "
                + "FROM rooms WHERE room_number = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, roomNumber);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRoom(rs);
                }
            }
        }
        return null;
    }

    public synchronized Room addRoom(Room room) throws SQLException {
        if (getRoomByNumber(room.getRoomNumber()) != null) {
            throw new IllegalStateException("Room " + room.getRoomNumber() + " already exists.");
        }
        String sql = """
                INSERT INTO rooms (room_number, category, floor, price_per_night, description, facilities, is_available, maintenance_blocked)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, room.getRoomNumber());
            ps.setString(2, room.getCategory());
            ps.setInt(3, room.getFloor());
            ps.setDouble(4, room.getPricePerNight());
            ps.setString(5, room.getDescription());
            ps.setString(6, room.getFacilities());
            ps.setInt(7, room.isAvailable() ? 1 : 0);
            ps.setInt(8, room.isAvailable() ? 0 : 1);
            ps.executeUpdate();
            return room;
        }
    }

    public synchronized Room updateRoom(Room room) throws SQLException {
        if (getRoomByNumber(room.getRoomNumber()) == null) {
            throw new NoSuchElementException("Room " + room.getRoomNumber() + " not found.");
        }
        String sql = """
                UPDATE rooms
                SET category = ?, floor = ?, price_per_night = ?, description = ?, facilities = ?,
                    maintenance_blocked = ?
                WHERE room_number = ?
                """;
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, room.getCategory());
            ps.setInt(2, room.getFloor());
            ps.setDouble(3, room.getPricePerNight());
            ps.setString(4, room.getDescription());
            ps.setString(5, room.getFacilities());
            ps.setInt(6, room.isAvailable() ? 0 : 1);
            ps.setString(7, room.getRoomNumber());
            ps.executeUpdate();
            syncRoomAvailability(conn);
        }
        return getRoomByNumber(room.getRoomNumber());
    }

    public synchronized void updateRoomAvailability(String roomNumber, boolean available) throws SQLException {
        if (getRoomByNumber(roomNumber) == null) {
            throw new NoSuchElementException("Room " + roomNumber + " not found.");
        }
        String sql = "UPDATE rooms SET maintenance_blocked = ? WHERE room_number = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, available ? 0 : 1);
            ps.setString(2, roomNumber);
            ps.executeUpdate();
            syncRoomAvailability(conn);
        }
    }

    public synchronized void deleteRoom(String roomNumber) throws SQLException {
        if (getRoomByNumber(roomNumber) == null) {
            throw new NoSuchElementException("Room " + roomNumber + " not found.");
        }
        try (Connection conn = dbConnection.getConnection()) {
            String checkConfirmed = "SELECT COUNT(*) FROM reservations WHERE room_number = ? AND booking_status = 'CONFIRMED'";
            try (PreparedStatement ps = conn.prepareStatement(checkConfirmed)) {
                ps.setString(1, roomNumber);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next() && rs.getInt(1) > 0) {
                        throw new IllegalStateException("Cannot delete Room " + roomNumber + " while it has active confirmed reservations.");
                    }
                }
            }

            String checkAny = "SELECT COUNT(*) FROM reservations WHERE room_number = ?";
            try (PreparedStatement ps = conn.prepareStatement(checkAny)) {
                ps.setString(1, roomNumber);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next() && rs.getInt(1) > 0) {
                        throw new IllegalStateException("Cannot delete Room " + roomNumber + " because it is referenced by historical reservations. Mark it unavailable instead.");
                    }
                }
            }

            try (PreparedStatement psDel = conn.prepareStatement("DELETE FROM rooms WHERE room_number = ?")) {
                psDel.setString(1, roomNumber);
                psDel.executeUpdate();
            }
        }
    }

    public List<Room> getAvailableRoomsForDates(LocalDate checkIn, LocalDate checkOut, String categoryFilter) throws SQLException {
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT rm.room_number, rm.category, rm.floor, rm.price_per_night, rm.description, rm.facilities, rm.is_available, rm.maintenance_blocked ")
           .append("FROM rooms rm ")
           .append("WHERE COALESCE(rm.maintenance_blocked, 0) = 0 ")
           .append("  AND NOT EXISTS ( ")
           .append("    SELECT 1 FROM reservations res ")
           .append("    WHERE res.room_number = rm.room_number ")
           .append("      AND res.booking_status = 'CONFIRMED' ")
           .append("      AND res.check_in_date < ? ")
           .append("      AND res.check_out_date > ? ")
           .append(") ");

        boolean filterByCategory = categoryFilter != null
                && !categoryFilter.isBlank()
                && !"All Categories".equalsIgnoreCase(categoryFilter);
        if (filterByCategory) {
            if ("Suite Room".equalsIgnoreCase(categoryFilter) || "Executive Suite".equalsIgnoreCase(categoryFilter)) {
                sql.append("AND (rm.category = 'Suite Room' OR rm.category = 'Executive Suite') ");
            } else {
                sql.append("AND rm.category = ? ");
            }
        }
        sql.append("ORDER BY rm.room_number ASC");

        List<Room> rooms = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            ps.setString(1, checkOut.toString());
            ps.setString(2, checkIn.toString());
            if (filterByCategory
                    && !"Suite Room".equalsIgnoreCase(categoryFilter)
                    && !"Executive Suite".equalsIgnoreCase(categoryFilter)) {
                ps.setString(3, categoryFilter);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Room room = mapRoom(rs);
                    room.setAvailable(true);
                    rooms.add(room);
                }
            }
        }
        return rooms;
    }

    public boolean isRoomAvailableForDates(String roomNumber, LocalDate checkIn, LocalDate checkOut) throws SQLException {
        try (Connection conn = dbConnection.getConnection()) {
            return isRoomAvailableForDates(conn, roomNumber, checkIn, checkOut);
        }
    }

    private boolean isRoomAvailableForDates(Connection conn, String roomNumber, LocalDate checkIn, LocalDate checkOut) throws SQLException {
        String maintSql = "SELECT COALESCE(maintenance_blocked, 0) FROM rooms WHERE room_number = ?";
        try (PreparedStatement psMaint = conn.prepareStatement(maintSql)) {
            psMaint.setString(1, roomNumber);
            try (ResultSet rs = psMaint.executeQuery()) {
                if (!rs.next() || rs.getInt(1) == 1) {
                    return false;
                }
            }
        }

        String sql = """
                SELECT COUNT(*) FROM reservations
                WHERE room_number = ?
                  AND booking_status = 'CONFIRMED'
                  AND check_in_date < ?
                  AND check_out_date > ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, roomNumber);
            ps.setString(2, checkOut.toString());
            ps.setString(3, checkIn.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) == 0;
            }
        }
    }

    public synchronized void createReservationAtomic(Reservation reservation, Payment payment) throws SQLException {
        String insertCustomerSql = "INSERT INTO customers (name, phone, email) VALUES (?, ?, ?)";
        String insertReservationSql = """
                INSERT INTO reservations (
                    booking_id, customer_id, room_number, check_in_date, check_out_date,
                    number_of_nights, total_amount, booking_status, payment_status, payment_method, created_at, user_id
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        String insertPaymentSql = """
                INSERT INTO payments (
                    payment_id, booking_id, amount, payment_method, payment_details, status, transaction_date
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """;

        try (Connection conn = dbConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                if (!isRoomAvailableForDates(conn, reservation.getRoom().getRoomNumber(),
                        reservation.getCheckInDate(), reservation.getCheckOutDate())) {
                    throw new IllegalStateException("Room " + reservation.getRoom().getRoomNumber()
                            + " is unavailable or already booked for the selected dates.");
                }

                int customerId;
                try (PreparedStatement psCustomer = conn.prepareStatement(insertCustomerSql, Statement.RETURN_GENERATED_KEYS)) {
                    psCustomer.setString(1, reservation.getCustomer().getName());
                    psCustomer.setString(2, reservation.getCustomer().getPhone());
                    psCustomer.setString(3, reservation.getCustomer().getEmail());
                    psCustomer.executeUpdate();
                    try (ResultSet keys = psCustomer.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("Failed to retrieve generated customer ID.");
                        }
                        customerId = keys.getInt(1);
                        reservation.getCustomer().setCustomerId(customerId);
                    }
                }

                try (PreparedStatement psRes = conn.prepareStatement(insertReservationSql)) {
                    psRes.setString(1, reservation.getBookingId());
                    psRes.setInt(2, customerId);
                    psRes.setString(3, reservation.getRoom().getRoomNumber());
                    psRes.setString(4, reservation.getCheckInDate().toString());
                    psRes.setString(5, reservation.getCheckOutDate().toString());
                    psRes.setLong(6, reservation.getNumberOfNights());
                    psRes.setDouble(7, reservation.getTotalAmount());
                    psRes.setString(8, reservation.getBookingStatus());
                    psRes.setString(9, reservation.getPaymentStatus());
                    psRes.setString(10, reservation.getPaymentMethod());
                    psRes.setString(11, reservation.getCreatedAt());
                    if (reservation.getUserId() != null) {
                        psRes.setInt(12, reservation.getUserId());
                    } else {
                        psRes.setNull(12, Types.INTEGER);
                    }
                    psRes.executeUpdate();
                }

                try (PreparedStatement psPay = conn.prepareStatement(insertPaymentSql)) {
                    psPay.setString(1, payment.getPaymentId());
                    psPay.setString(2, payment.getBookingId());
                    psPay.setDouble(3, payment.getAmount());
                    psPay.setString(4, payment.getPaymentMethod());
                    psPay.setString(5, payment.getPaymentDetails());
                    psPay.setString(6, payment.getStatus());
                    psPay.setString(7, payment.getTransactionDate());
                    psPay.executeUpdate();
                }

                syncRoomAvailability(conn);
                conn.commit();
            } catch (SQLException | RuntimeException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public synchronized Reservation cancelReservation(String bookingId) throws SQLException {
        String updateReservationSql = """
                UPDATE reservations
                SET booking_status = 'CANCELLED', payment_status = 'REFUNDED'
                WHERE UPPER(booking_id) = UPPER(?) AND booking_status = 'CONFIRMED'
                """;
        String updatePaymentSql = "UPDATE payments SET status = 'REFUNDED' WHERE UPPER(booking_id) = UPPER(?)";

        try (Connection conn = dbConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                Reservation existing = getReservationByBookingId(conn, bookingId);
                if (existing == null) {
                    throw new NoSuchElementException("No reservation found with Booking ID: " + bookingId);
                }
                if ("CANCELLED".equalsIgnoreCase(existing.getBookingStatus())) {
                    throw new IllegalStateException("Reservation " + existing.getBookingId() + " is already cancelled.");
                }

                try (PreparedStatement psRes = conn.prepareStatement(updateReservationSql)) {
                    psRes.setString(1, existing.getBookingId());
                    psRes.executeUpdate();
                }

                try (PreparedStatement psPay = conn.prepareStatement(updatePaymentSql)) {
                    psPay.setString(1, existing.getBookingId());
                    psPay.executeUpdate();
                }

                syncRoomAvailability(conn);
                conn.commit();

                existing.setBookingStatus("CANCELLED");
                existing.setPaymentStatus("REFUNDED");
                return existing;
            } catch (SQLException | RuntimeException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public Reservation getReservationByBookingId(String bookingId) throws SQLException {
        try (Connection conn = dbConnection.getConnection()) {
            return getReservationByBookingId(conn, bookingId);
        }
    }

    private Reservation getReservationByBookingId(Connection conn, String bookingId) throws SQLException {
        String sql = baseReservationSelect() + " WHERE UPPER(res.booking_id) = UPPER(?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, bookingId.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapReservation(rs);
                }
            }
        }
        return null;
    }

    public List<Reservation> getAllReservations() throws SQLException {
        String sql = baseReservationSelect() + " ORDER BY res.created_at DESC, res.booking_id DESC";
        List<Reservation> list = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapReservation(rs));
            }
        }
        return list;
    }

    public List<Reservation> searchReservations(String keyword) throws SQLException {
        if (keyword == null || keyword.isBlank()) {
            return getAllReservations();
        }
        String pattern = "%" + keyword.trim() + "%";
        String sql = baseReservationSelect()
                + " WHERE res.booking_id LIKE ? OR c.name LIKE ? OR c.phone LIKE ? OR rm.room_number LIKE ?"
                + " ORDER BY res.created_at DESC, res.booking_id DESC";
        List<Reservation> list = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, pattern);
            ps.setString(2, pattern);
            ps.setString(3, pattern);
            ps.setString(4, pattern);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapReservation(rs));
                }
            }
        }
        return list;
    }

    public List<Reservation> getReservationsForCustomer(int userId, String email, String phone) throws SQLException {
        String sql = baseReservationSelect()
                + " WHERE res.user_id = ? "
                + (email != null && !email.isBlank() ? " OR (res.user_id IS NULL AND LOWER(c.email) = ?) " : "")
                + (phone != null && !phone.isBlank() ? " OR (res.user_id IS NULL AND c.phone = ?) " : "")
                + " ORDER BY res.created_at DESC, res.booking_id DESC";
        List<Reservation> list = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            int idx = 1;
            ps.setInt(idx++, userId);
            if (email != null && !email.isBlank()) {
                ps.setString(idx++, email.trim().toLowerCase());
            }
            if (phone != null && !phone.isBlank()) {
                ps.setString(idx, AuthRepository.normalizePhone(phone));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapReservation(rs));
                }
            }
        }
        return list;
    }

    public Payment getPaymentByBookingId(String bookingId) throws SQLException {
        String sql = "SELECT payment_id, booking_id, amount, payment_method, payment_details, status, transaction_date "
                + "FROM payments WHERE UPPER(booking_id) = UPPER(?)";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, bookingId.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapPayment(rs);
                }
            }
        }
        return null;
    }

    public List<Payment> getAllPayments() throws SQLException {
        String sql = "SELECT payment_id, booking_id, amount, payment_method, payment_details, status, transaction_date "
                + "FROM payments ORDER BY transaction_date DESC";
        List<Payment> list = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapPayment(rs));
            }
        }
        return list;
    }

    public List<Map<String, Object>> getCategoryReport() throws SQLException {
        String sql = """
                SELECT rm.category,
                       COUNT(res.booking_id) AS total_bookings,
                       SUM(CASE WHEN res.booking_status = 'CONFIRMED' THEN 1 ELSE 0 END) AS confirmed_bookings,
                       SUM(CASE WHEN res.booking_status = 'CANCELLED' THEN 1 ELSE 0 END) AS cancelled_bookings,
                       COALESCE(SUM(CASE WHEN res.booking_status = 'CONFIRMED' AND res.payment_status = 'PAID' THEN res.total_amount ELSE 0 END), 0) AS revenue
                FROM rooms rm
                LEFT JOIN reservations res ON rm.room_number = res.room_number
                GROUP BY rm.category
                ORDER BY revenue DESC
                """;
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("category", rs.getString("category"));
                m.put("totalBookings", rs.getInt("total_bookings"));
                m.put("confirmedBookings", rs.getInt("confirmed_bookings"));
                m.put("cancelledBookings", rs.getInt("cancelled_bookings"));
                m.put("revenue", rs.getDouble("revenue"));
                rows.add(m);
            }
        }
        return rows;
    }

    public synchronized void syncRoomAvailability() throws SQLException {
        try (Connection conn = dbConnection.getConnection()) {
            syncRoomAvailability(conn);
        }
    }

    private void syncRoomAvailability(Connection conn) throws SQLException {
        String today = LocalDate.now().toString();
        String sql = """
                UPDATE rooms
                SET is_available = CASE
                    WHEN COALESCE(maintenance_blocked, 0) = 1 THEN 0
                    WHEN EXISTS (
                        SELECT 1 FROM reservations res
                        WHERE res.room_number = rooms.room_number
                          AND res.booking_status = 'CONFIRMED'
                          AND res.check_in_date <= ?
                          AND res.check_out_date > ?
                    ) THEN 0
                    ELSE 1
                END
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, today);
            ps.setString(2, today);
            ps.executeUpdate();
        }
    }

    public int getTotalRoomsCount() throws SQLException {
        return querySingleInt("SELECT COUNT(*) FROM rooms");
    }

    public int getAvailableRoomsCount() throws SQLException {
        syncRoomAvailability();
        return querySingleInt("SELECT COUNT(*) FROM rooms WHERE is_available = 1");
    }

    public int getBookedRoomsCount() throws SQLException {
        syncRoomAvailability();
        return querySingleInt("SELECT COUNT(*) FROM rooms WHERE is_available = 0");
    }

    public int getConfirmedBookingsCount() throws SQLException {
        return querySingleInt("SELECT COUNT(*) FROM reservations WHERE booking_status = 'CONFIRMED'");
    }

    public int getCancelledBookingsCount() throws SQLException {
        return querySingleInt("SELECT COUNT(*) FROM reservations WHERE booking_status = 'CANCELLED'");
    }

    public int getTotalBookingsCount() throws SQLException {
        return querySingleInt("SELECT COUNT(*) FROM reservations");
    }

    public double getTotalRevenue() throws SQLException {
        String sql = "SELECT COALESCE(SUM(total_amount), 0) FROM reservations WHERE booking_status = 'CONFIRMED' AND payment_status = 'PAID'";
        try (Connection conn = dbConnection.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getDouble(1) : 0.0;
        }
    }

    public boolean bookingIdExists(String bookingId) throws SQLException {
        String sql = "SELECT 1 FROM reservations WHERE booking_id = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, bookingId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private int querySingleInt(String sql) throws SQLException {
        try (Connection conn = dbConnection.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private String baseReservationSelect() {
        return """
                SELECT res.booking_id, res.check_in_date, res.check_out_date, res.number_of_nights,
                       res.total_amount, res.booking_status, res.payment_status, res.payment_method, res.created_at, res.user_id,
                       c.customer_id, c.name AS customer_name, c.phone AS customer_phone, c.email AS customer_email,
                       rm.room_number, rm.category, rm.floor, rm.price_per_night, rm.description, rm.facilities, rm.is_available
                FROM reservations res
                JOIN customers c ON res.customer_id = c.customer_id
                JOIN rooms rm ON res.room_number = rm.room_number
                """;
    }

    private Room mapRoom(ResultSet rs) throws SQLException {
        return RoomFactory.createRoom(
                rs.getString("category"),
                rs.getString("room_number"),
                rs.getInt("floor"),
                rs.getDouble("price_per_night"),
                rs.getString("description"),
                rs.getString("facilities"),
                rs.getInt("is_available") == 1
        );
    }

    private Reservation mapReservation(ResultSet rs) throws SQLException {
        Customer customer = new Customer(
                rs.getInt("customer_id"),
                rs.getString("customer_name"),
                rs.getString("customer_phone"),
                rs.getString("customer_email")
        );
        Room room = mapRoom(rs);
        Reservation res = new Reservation(
                rs.getString("booking_id"),
                customer,
                room,
                LocalDate.parse(rs.getString("check_in_date")),
                LocalDate.parse(rs.getString("check_out_date")),
                rs.getLong("number_of_nights"),
                rs.getDouble("total_amount"),
                rs.getString("booking_status"),
                rs.getString("payment_status"),
                rs.getString("payment_method"),
                rs.getString("created_at")
        );
        int uid = rs.getInt("user_id");
        res.setUserId(rs.wasNull() ? null : uid);
        return res;
    }

    private Payment mapPayment(ResultSet rs) throws SQLException {
        return new Payment(
                rs.getString("payment_id"),
                rs.getString("booking_id"),
                rs.getDouble("amount"),
                rs.getString("payment_method"),
                rs.getString("payment_details"),
                rs.getString("status"),
                rs.getString("transaction_date")
        );
    }
}
