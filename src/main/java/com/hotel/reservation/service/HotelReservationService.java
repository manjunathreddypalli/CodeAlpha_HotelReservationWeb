package com.hotel.reservation.service;

import com.hotel.reservation.model.Customer;
import com.hotel.reservation.model.Payment;
import com.hotel.reservation.model.Reservation;
import com.hotel.reservation.model.Room;
import com.hotel.reservation.model.RoomFactory;
import com.hotel.reservation.model.UserAccount;
import com.hotel.reservation.repository.AuthRepository;
import com.hotel.reservation.repository.HotelRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@Service
public class HotelReservationService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter DATE_COMPACT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final HotelRepository hotelRepository;
    private final AuthRepository authRepository;
    private final PaymentService paymentService;

    public HotelReservationService(HotelRepository hotelRepository,
                                   AuthRepository authRepository,
                                   PaymentService paymentService) {
        this.hotelRepository = hotelRepository;
        this.authRepository = authRepository;
        this.paymentService = paymentService;
    }

    public static class AdminDashboardStats {
        private final int totalRooms;
        private final int availableRooms;
        private final int occupiedRooms;
        private final int totalCustomers;
        private final int confirmedBookings;
        private final int cancelledBookings;
        private final int totalReservations;
        private final double totalRevenue;

        public AdminDashboardStats(int totalRooms, int availableRooms, int occupiedRooms,
                                   int totalCustomers, int confirmedBookings, int cancelledBookings,
                                   int totalReservations, double totalRevenue) {
            this.totalRooms = totalRooms;
            this.availableRooms = availableRooms;
            this.occupiedRooms = occupiedRooms;
            this.totalCustomers = totalCustomers;
            this.confirmedBookings = confirmedBookings;
            this.cancelledBookings = cancelledBookings;
            this.totalReservations = totalReservations;
            this.totalRevenue = totalRevenue;
        }

        public int getTotalRooms() { return totalRooms; }
        public int getAvailableRooms() { return availableRooms; }
        public int getOccupiedRooms() { return occupiedRooms; }
        public int getTotalCustomers() { return totalCustomers; }
        public int getConfirmedBookings() { return confirmedBookings; }
        public int getCancelledBookings() { return cancelledBookings; }
        public int getTotalReservations() { return totalReservations; }
        public double getTotalRevenue() { return totalRevenue; }
    }

    public static class PublicOverviewStats {
        private final int totalRooms;
        private final int availableRooms;
        private final int bookedRooms;

        public PublicOverviewStats(int totalRooms, int availableRooms, int bookedRooms) {
            this.totalRooms = totalRooms;
            this.availableRooms = availableRooms;
            this.bookedRooms = bookedRooms;
        }

        public int getTotalRooms() { return totalRooms; }
        public int getAvailableRooms() { return availableRooms; }
        public int getBookedRooms() { return bookedRooms; }
    }

    public static class BookingOutcome {
        private final boolean success;
        private final String message;
        private final Reservation reservation;
        private final Payment payment;

        public BookingOutcome(boolean success, String message, Reservation reservation, Payment payment) {
            this.success = success;
            this.message = message;
            this.reservation = reservation;
            this.payment = payment;
        }

        public boolean isSuccess() { return success; }
        public String getMessage() { return message; }
        public Reservation getReservation() { return reservation; }
        public Payment getPayment() { return payment; }
    }

    public PublicOverviewStats getPublicOverview() throws SQLException {
        return new PublicOverviewStats(
                hotelRepository.getTotalRoomsCount(),
                hotelRepository.getAvailableRoomsCount(),
                hotelRepository.getBookedRoomsCount()
        );
    }

    public List<Room> getAllRooms(String category) throws SQLException {
        hotelRepository.syncRoomAvailability();
        List<Room> rooms = hotelRepository.getAllRooms();
        if (category != null && !category.isBlank() && !"All Categories".equalsIgnoreCase(category)) {
            if ("Suite Room".equalsIgnoreCase(category) || "Executive Suite".equalsIgnoreCase(category)) {
                return rooms.stream()
                        .filter(r -> r.getCategory().equalsIgnoreCase("Suite Room")
                                || r.getCategory().equalsIgnoreCase("Executive Suite"))
                        .toList();
            }
            return rooms.stream()
                    .filter(r -> r.getCategory().equalsIgnoreCase(category.trim()))
                    .toList();
        }
        return rooms;
    }

    public List<Room> searchAvailableRooms(LocalDate checkIn, LocalDate checkOut, String category) throws SQLException {
        ValidationUtil.validateDates(checkIn, checkOut);
        return hotelRepository.getAvailableRoomsForDates(checkIn, checkOut, category);
    }

    public BookingOutcome createBooking(Integer userId, String customerName, String phone, String email,
                                        String roomNumber, LocalDate checkIn, LocalDate checkOut,
                                        String paymentMethod, String accountOrCard, String expiry,
                                        String cvv, boolean simulateFailure) throws SQLException {
        ValidationUtil.validateCustomer(customerName, phone, email);
        ValidationUtil.validateDates(checkIn, checkOut);

        if (roomNumber == null || roomNumber.isBlank()) {
            throw new IllegalArgumentException("Please select an available room.");
        }

        Room room = hotelRepository.getRoomByNumber(roomNumber.trim());
        if (room == null) {
            throw new NoSuchElementException("Selected room " + roomNumber + " does not exist.");
        }

        if (!hotelRepository.isRoomAvailableForDates(room.getRoomNumber(), checkIn, checkOut)) {
            throw new IllegalStateException("Room " + room.getRoomNumber()
                    + " is unavailable or already booked for the selected dates (" + checkIn + " to " + checkOut + ").");
        }

        long nights = ChronoUnit.DAYS.between(checkIn, checkOut);
        double totalAmount = room.calculatePrice(nights);
        String bookingId = generateUniqueBookingId();

        PaymentService.PaymentResult paymentResult = paymentService.processPayment(
                bookingId, totalAmount, paymentMethod, accountOrCard, expiry, cvv, simulateFailure);

        if (!paymentResult.isSuccess()) {
            return new BookingOutcome(false, paymentResult.getMessage(), null, paymentResult.getPayment());
        }

        Customer customer = new Customer(customerName.trim(), AuthRepository.normalizePhone(phone), email.trim().toLowerCase());
        String now = LocalDateTime.now().format(TIMESTAMP_FORMAT);
        Reservation reservation = new Reservation(
                bookingId,
                customer,
                room,
                checkIn,
                checkOut,
                nights,
                totalAmount,
                "CONFIRMED",
                paymentResult.getPayment().getStatus(),
                paymentMethod,
                now
        );
        reservation.setUserId(userId);

        hotelRepository.createReservationAtomic(reservation, paymentResult.getPayment());
        return new BookingOutcome(
                true,
                "Booking confirmed! Booking ID: " + bookingId + ". " + paymentResult.getMessage(),
                reservation,
                paymentResult.getPayment()
        );
    }

    public Reservation findReservationForUser(String bookingId, UserAccount requester) throws SQLException {
        if (bookingId == null || bookingId.isBlank()) {
            throw new IllegalArgumentException("Please enter a Booking ID.");
        }
        Reservation reservation = hotelRepository.getReservationByBookingId(bookingId.trim());
        if (reservation == null) {
            throw new NoSuchElementException("No reservation found with Booking ID: " + bookingId.trim());
        }
        enforceOwnershipOrAdmin(reservation, requester);
        return reservation;
    }

    public Reservation cancelReservationForUser(String bookingId, UserAccount requester) throws SQLException {
        Reservation existing = findReservationForUser(bookingId, requester);
        boolean isAdmin = "ROLE_ADMIN".equalsIgnoreCase(requester.getRoleName());

        if (!isAdmin && LocalDate.now().isAfter(existing.getCheckInDate())) {
            throw new IllegalStateException("Self-cancellation is not permitted after the check-in date ("
                    + existing.getCheckInDate() + "). Please contact hotel reception.");
        }
        return hotelRepository.cancelReservation(existing.getBookingId());
    }

    public List<Reservation> getCustomerReservations(UserAccount user, String keyword, String status) throws SQLException {
        List<Reservation> own = hotelRepository.getReservationsForCustomer(
                user.getUserId(), user.getEmail(), user.getPhone());
        return filterReservations(own, keyword, status);
    }

    public List<Reservation> searchAllReservations(String keyword, String status) throws SQLException {
        List<Reservation> results = hotelRepository.searchReservations(keyword);
        return filterReservations(results, null, status);
    }

    public Payment getPaymentForBooking(String bookingId) throws SQLException {
        return hotelRepository.getPaymentByBookingId(bookingId);
    }

    public AdminDashboardStats getAdminDashboardStats() throws SQLException {
        return new AdminDashboardStats(
                hotelRepository.getTotalRoomsCount(),
                hotelRepository.getAvailableRoomsCount(),
                hotelRepository.getBookedRoomsCount(),
                authRepository.countCustomers(),
                hotelRepository.getConfirmedBookingsCount(),
                hotelRepository.getCancelledBookingsCount(),
                hotelRepository.getTotalBookingsCount(),
                hotelRepository.getTotalRevenue()
        );
    }

    // --- Admin Room Management ---

    public Room addRoom(String roomNumber, String category, int floor, double pricePerNight,
                        String description, String facilities, boolean available) throws SQLException {
        validateRoomInput(roomNumber, category, floor, pricePerNight, description, facilities);
        Room room = RoomFactory.createRoom(
                category.trim(), roomNumber.trim(), floor, pricePerNight,
                description.trim(), facilities.trim(), available);
        return hotelRepository.addRoom(room);
    }

    public Room updateRoom(String roomNumber, String category, int floor, double pricePerNight,
                           String description, String facilities, boolean available) throws SQLException {
        validateRoomInput(roomNumber, category, floor, pricePerNight, description, facilities);
        Room room = RoomFactory.createRoom(
                category.trim(), roomNumber.trim(), floor, pricePerNight,
                description.trim(), facilities.trim(), available);
        return hotelRepository.updateRoom(room);
    }

    public void updateRoomAvailability(String roomNumber, boolean available) throws SQLException {
        if (roomNumber == null || roomNumber.isBlank()) {
            throw new IllegalArgumentException("Room number is required.");
        }
        hotelRepository.updateRoomAvailability(roomNumber.trim(), available);
    }

    public void deleteRoom(String roomNumber) throws SQLException {
        if (roomNumber == null || roomNumber.isBlank()) {
            throw new IllegalArgumentException("Room number is required.");
        }
        hotelRepository.deleteRoom(roomNumber.trim());
    }

    public List<Payment> getAllPayments() throws SQLException {
        return hotelRepository.getAllPayments();
    }

    public List<Map<String, Object>> getBookingReports() throws SQLException {
        return hotelRepository.getCategoryReport();
    }

    private void enforceOwnershipOrAdmin(Reservation r, UserAccount requester) {
        if ("ROLE_ADMIN".equalsIgnoreCase(requester.getRoleName())) {
            return;
        }
        boolean ownsByUserId = r.getUserId() != null && r.getUserId() == requester.getUserId();
        boolean ownsByEmail = r.getUserId() == null && requester.getEmail() != null
                && requester.getEmail().equalsIgnoreCase(r.getCustomer().getEmail());
        boolean ownsByPhone = r.getUserId() == null && requester.getPhone() != null
                && requester.getPhone().equals(r.getCustomer().getPhone());
        if (!ownsByUserId && !ownsByEmail && !ownsByPhone) {
            throw new AccessDeniedException("You are not authorized to access reservation " + r.getBookingId() + ".");
        }
    }

    private List<Reservation> filterReservations(List<Reservation> source, String keyword, String status) {
        return source.stream().filter(r -> {
            if (status != null && !status.isBlank() && !"All".equalsIgnoreCase(status)
                    && !"All Statuses".equalsIgnoreCase(status)
                    && !r.getBookingStatus().equalsIgnoreCase(status.trim())) {
                return false;
            }
            if (keyword != null && !keyword.isBlank()) {
                String kw = keyword.trim().toLowerCase();
                return r.getBookingId().toLowerCase().contains(kw)
                        || r.getCustomer().getName().toLowerCase().contains(kw)
                        || r.getCustomer().getPhone().toLowerCase().contains(kw)
                        || r.getRoom().getRoomNumber().toLowerCase().contains(kw);
            }
            return true;
        }).toList();
    }

    private void validateRoomInput(String roomNumber, String category, int floor, double pricePerNight,
                                   String description, String facilities) {
        if (roomNumber == null || roomNumber.isBlank() || !roomNumber.trim().matches("^[A-Za-z0-9-]{2,10}$")) {
            throw new IllegalArgumentException("Room number must be 2–10 alphanumeric characters (e.g., 105, 305).");
        }
        if (category == null || category.isBlank()) {
            throw new IllegalArgumentException("Room category is required.");
        }
        if (floor < 1 || floor > 50) {
            throw new IllegalArgumentException("Floor must be between 1 and 50.");
        }
        if (pricePerNight <= 0) {
            throw new IllegalArgumentException("Price per night must be greater than 0.");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Room description is required.");
        }
        if (facilities == null || facilities.isBlank()) {
            throw new IllegalArgumentException("Room facilities are required.");
        }
    }

    private String generateUniqueBookingId() throws SQLException {
        String datePart = LocalDate.now().format(DATE_COMPACT);
        for (int attempt = 0; attempt < 20; attempt++) {
            int randomNum = 1000 + RANDOM.nextInt(9000);
            String candidate = "HRS-" + datePart + "-" + randomNum;
            if (!hotelRepository.bookingIdExists(candidate)) {
                return candidate;
            }
        }
        return "HRS-" + datePart + "-" + (System.currentTimeMillis() % 100000);
    }
}
