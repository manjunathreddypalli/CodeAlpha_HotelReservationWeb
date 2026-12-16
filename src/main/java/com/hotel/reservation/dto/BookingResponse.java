package com.hotel.reservation.dto;

import com.hotel.reservation.model.Customer;
import com.hotel.reservation.model.Payment;
import com.hotel.reservation.model.Reservation;

public record BookingResponse(
        boolean success,
        String message,
        String bookingId,
        String bookingStatus,
        String paymentStatus,
        String paymentMethod,
        String paymentId,
        String paymentDetails,
        String transactionDate,
        String checkInDate,
        String checkOutDate,
        long numberOfNights,
        double totalAmount,
        String createdAt,
        Customer customer,
        RoomDto room
) {
    public static BookingResponse from(Reservation reservation, Payment payment, String message, boolean success) {
        return new BookingResponse(
                success,
                message,
                reservation != null ? reservation.getBookingId() : (payment != null ? payment.getBookingId() : null),
                reservation != null ? reservation.getBookingStatus() : "NOT_CREATED",
                reservation != null ? reservation.getPaymentStatus() : (payment != null ? payment.getStatus() : null),
                reservation != null ? reservation.getPaymentMethod() : (payment != null ? payment.getPaymentMethod() : null),
                payment != null ? payment.getPaymentId() : null,
                payment != null ? payment.getPaymentDetails() : null,
                payment != null ? payment.getTransactionDate() : null,
                reservation != null ? reservation.getCheckInDate().toString() : null,
                reservation != null ? reservation.getCheckOutDate().toString() : null,
                reservation != null ? reservation.getNumberOfNights() : 0,
                reservation != null ? reservation.getTotalAmount() : (payment != null ? payment.getAmount() : 0.0),
                reservation != null ? reservation.getCreatedAt() : null,
                reservation != null ? reservation.getCustomer() : null,
                reservation != null && reservation.getRoom() != null ? RoomDto.fromRoom(reservation.getRoom()) : null
        );
    }
}
