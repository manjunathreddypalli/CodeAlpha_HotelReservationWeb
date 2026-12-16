package com.hotel.reservation.controller;

import com.hotel.reservation.dto.BookingResponse;
import com.hotel.reservation.model.Payment;
import com.hotel.reservation.model.Reservation;
import com.hotel.reservation.model.UserAccount;
import com.hotel.reservation.security.AuthenticatedUserPrincipal;
import com.hotel.reservation.service.AuthService;
import com.hotel.reservation.service.HotelReservationService;
import com.hotel.reservation.service.HotelReservationService.PublicOverviewStats;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class DashboardController {
    private final HotelReservationService service;
    private final AuthService authService;

    public DashboardController(HotelReservationService service, AuthService authService) {
        this.service = service;
        this.authService = authService;
    }

    @GetMapping("/public/overview")
    public PublicOverviewStats getPublicOverview() throws SQLException {
        return service.getPublicOverview();
    }

    @GetMapping("/customer/dashboard")
    public Map<String, Object> getCustomerDashboard(@AuthenticationPrincipal AuthenticatedUserPrincipal principal) throws SQLException {
        UserAccount user = authService.getById(principal.getUserId());
        PublicOverviewStats overview = service.getPublicOverview();
        List<Reservation> own = service.getCustomerReservations(user, null, null);

        long activeCount = own.stream().filter(r -> "CONFIRMED".equalsIgnoreCase(r.getBookingStatus())).count();
        double totalSpent = own.stream()
                .filter(r -> "CONFIRMED".equalsIgnoreCase(r.getBookingStatus()) && "PAID".equalsIgnoreCase(r.getPaymentStatus()))
                .mapToDouble(Reservation::getTotalAmount)
                .sum();

        List<BookingResponse> recent = new ArrayList<>();
        for (int i = 0; i < Math.min(6, own.size()); i++) {
            Reservation r = own.get(i);
            Payment p = service.getPaymentForBooking(r.getBookingId());
            recent.add(BookingResponse.from(r, p, "OK", true));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("customerName", user.getFullName());
        result.put("totalRooms", overview.getTotalRooms());
        result.put("availableRooms", overview.getAvailableRooms());
        result.put("activeReservations", activeCount);
        result.put("totalReservations", own.size());
        result.put("totalSpent", totalSpent);
        result.put("recentReservations", recent);
        return result;
    }
}
