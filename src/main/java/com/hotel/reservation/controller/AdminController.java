package com.hotel.reservation.controller;

import com.hotel.reservation.dto.AdminDtos.AdminProvisionRequest;
import com.hotel.reservation.dto.AdminDtos.RoomAvailabilityRequest;
import com.hotel.reservation.dto.AdminDtos.RoomUpsertRequest;
import com.hotel.reservation.dto.BookingResponse;
import com.hotel.reservation.dto.RoomDto;
import com.hotel.reservation.model.Payment;
import com.hotel.reservation.model.Reservation;
import com.hotel.reservation.model.Room;
import com.hotel.reservation.model.UserAccount;
import com.hotel.reservation.service.AuthService;
import com.hotel.reservation.service.HotelReservationService;
import com.hotel.reservation.service.HotelReservationService.AdminDashboardStats;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {
    private final HotelReservationService hotelService;
    private final AuthService authService;

    public AdminController(HotelReservationService hotelService, AuthService authService) {
        this.hotelService = hotelService;
        this.authService = authService;
    }

    @GetMapping("/dashboard")
    public Map<String, Object> getAdminDashboard() throws SQLException {
        AdminDashboardStats stats = hotelService.getAdminDashboardStats();
        List<Reservation> all = hotelService.searchAllReservations(null, null);
        List<BookingResponse> recent = new ArrayList<>();
        for (int i = 0; i < Math.min(8, all.size()); i++) {
            Reservation r = all.get(i);
            Payment p = hotelService.getPaymentForBooking(r.getBookingId());
            recent.add(BookingResponse.from(r, p, "OK", true));
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("totalRooms", stats.getTotalRooms());
        res.put("availableRooms", stats.getAvailableRooms());
        res.put("occupiedRooms", stats.getOccupiedRooms());
        res.put("totalCustomers", stats.getTotalCustomers());
        res.put("confirmedBookings", stats.getConfirmedBookings());
        res.put("cancelledBookings", stats.getCancelledBookings());
        res.put("totalReservations", stats.getTotalReservations());
        res.put("totalRevenue", stats.getTotalRevenue());
        res.put("recentReservations", recent);
        return res;
    }

    @GetMapping("/rooms")
    public List<RoomDto> listAllRooms(@RequestParam(required = false) String category) throws SQLException {
        return hotelService.getAllRooms(category).stream().map(RoomDto::fromRoom).toList();
    }

    @PostMapping("/rooms")
    public ResponseEntity<RoomDto> addRoom(@RequestBody RoomUpsertRequest req) throws SQLException {
        Room created = hotelService.addRoom(
                req.roomNumber(), req.category(), req.floor(),
                req.pricePerNight(), req.description(), req.facilities(), req.available());
        return ResponseEntity.status(HttpStatus.CREATED).body(RoomDto.fromRoom(created));
    }

    @PutMapping("/rooms/{roomNumber}")
    public RoomDto updateRoom(@PathVariable String roomNumber, @RequestBody RoomUpsertRequest req) throws SQLException {
        Room updated = hotelService.updateRoom(
                roomNumber, req.category(), req.floor(),
                req.pricePerNight(), req.description(), req.facilities(), req.available());
        return RoomDto.fromRoom(updated);
    }

    @PatchMapping("/rooms/{roomNumber}/availability")
    public Map<String, Object> updateRoomAvailability(
            @PathVariable String roomNumber,
            @RequestBody RoomAvailabilityRequest req) throws SQLException {
        hotelService.updateRoomAvailability(roomNumber, req.available());
        return Map.of("roomNumber", roomNumber, "available", req.available());
    }

    @DeleteMapping("/rooms/{roomNumber}")
    public Map<String, String> deleteRoom(@PathVariable String roomNumber) throws SQLException {
        hotelService.deleteRoom(roomNumber);
        return Map.of("message", "Room " + roomNumber + " deleted successfully.");
    }

    @GetMapping("/reservations")
    public List<BookingResponse> listReservations(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status) throws SQLException {
        List<Reservation> list = hotelService.searchAllReservations(keyword, status);
        List<BookingResponse> out = new ArrayList<>();
        for (Reservation r : list) {
            Payment p = hotelService.getPaymentForBooking(r.getBookingId());
            out.add(BookingResponse.from(r, p, "OK", true));
        }
        return out;
    }

    @GetMapping("/customers")
    public List<Map<String, Object>> listCustomers() throws SQLException {
        return authService.getAllCustomerSummaries();
    }

    @GetMapping("/payments")
    public List<Payment> listPayments() throws SQLException {
        return hotelService.getAllPayments();
    }

    @GetMapping("/reports")
    public List<Map<String, Object>> getBookingReports() throws SQLException {
        return hotelService.getBookingReports();
    }

    @PostMapping("/admins")
    public ResponseEntity<Map<String, Object>> provisionAdmin(@RequestBody AdminProvisionRequest req) throws SQLException {
        UserAccount created = authService.provisionAdmin(req.fullName(), req.email(), req.tempPassword());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "userId", created.getUserId(),
                "fullName", created.getFullName(),
                "email", created.getEmail(),
                "role", created.getRoleName(),
                "mustChangePassword", created.isMustChangePassword()
        ));
    }
}
