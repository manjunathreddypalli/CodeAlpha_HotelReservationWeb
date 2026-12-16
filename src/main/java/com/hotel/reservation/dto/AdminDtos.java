package com.hotel.reservation.dto;

public final class AdminDtos {
    private AdminDtos() {
    }

    public record RoomUpsertRequest(
            String roomNumber,
            String category,
            int floor,
            double pricePerNight,
            String description,
            String facilities,
            boolean available
    ) {
    }

    public record RoomAvailabilityRequest(boolean available) {
    }

    public record AdminProvisionRequest(
            String fullName,
            String email,
            String tempPassword
    ) {
    }
}
