package com.hotel.reservation.controller;

import com.hotel.reservation.dto.BookingRequest;
import com.hotel.reservation.dto.BookingResponse;
import com.hotel.reservation.model.Payment;
import com.hotel.reservation.model.Reservation;
import com.hotel.reservation.model.UserAccount;
import com.hotel.reservation.security.AuthenticatedUserPrincipal;
import com.hotel.reservation.service.AuthService;
import com.hotel.reservation.service.HotelReservationService;
import com.hotel.reservation.service.HotelReservationService.BookingOutcome;
import com.hotel.reservation.service.ValidationUtil;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {
    private final HotelReservationService service;
    private final AuthService authService;

    public BookingController(HotelReservationService service, AuthService authService) {
        this.service = service;
        this.authService = authService;
    }

    @GetMapping
    public List<BookingResponse> listBookings(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status) throws SQLException {
        UserAccount requester = authService.getById(principal.getUserId());
        List<Reservation> reservations = "ROLE_ADMIN".equalsIgnoreCase(requester.getRoleName())
                ? service.searchAllReservations(keyword, status)
                : service.getCustomerReservations(requester, keyword, status);

        List<BookingResponse> responses = new ArrayList<>();
        for (Reservation r : reservations) {
            Payment p = service.getPaymentForBooking(r.getBookingId());
            responses.add(BookingResponse.from(r, p, "OK", true));
        }
        return responses;
    }

    @GetMapping("/{bookingId}")
    public BookingResponse getBooking(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable String bookingId) throws SQLException {
        UserAccount requester = authService.getById(principal.getUserId());
        Reservation reservation = service.findReservationForUser(bookingId, requester);
        Payment payment = service.getPaymentForBooking(reservation.getBookingId());
        return BookingResponse.from(reservation, payment, "Reservation loaded", true);
    }

    @PostMapping
    public ResponseEntity<BookingResponse> createBooking(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @RequestBody BookingRequest request) throws SQLException {
        LocalDate checkIn = ValidationUtil.parseDate(request.getCheckInDate(), "Check-in Date");
        LocalDate checkOut = ValidationUtil.parseDate(request.getCheckOutDate(), "Check-out Date");

        BookingOutcome outcome = service.createBooking(
                principal.getUserId(),
                request.getCustomerName(),
                request.getPhone(),
                request.getEmail(),
                request.getRoomNumber(),
                checkIn,
                checkOut,
                request.getPaymentMethod(),
                request.getAccountOrCard(),
                request.getExpiry(),
                request.getCvv(),
                request.isSimulateFailure()
        );

        if (!outcome.isSuccess()) {
            BookingResponse failedResponse = BookingResponse.from(
                    null, outcome.getPayment(), outcome.getMessage(), false);
            return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED).body(failedResponse);
        }

        BookingResponse response = BookingResponse.from(
                outcome.getReservation(), outcome.getPayment(), outcome.getMessage(), true);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/{bookingId}/cancel")
    public BookingResponse cancelBooking(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable String bookingId) throws SQLException {
        UserAccount requester = authService.getById(principal.getUserId());
        Reservation cancelled = service.cancelReservationForUser(bookingId, requester);
        Payment payment = service.getPaymentForBooking(cancelled.getBookingId());
        return BookingResponse.from(
                cancelled,
                payment,
                "Reservation " + cancelled.getBookingId() + " cancelled, simulated refund issued, and room availability restored.",
                true
        );
    }
}
