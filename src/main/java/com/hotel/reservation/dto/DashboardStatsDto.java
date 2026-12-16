package com.hotel.reservation.dto;

import java.util.List;

public record DashboardStatsDto(
        int totalRooms,
        int availableRooms,
        int bookedRooms,
        int confirmedBookings,
        int totalBookings,
        double totalRevenue,
        List<BookingResponse> recentReservations
) {
}
