package com.hotel.reservation.dto;

import com.hotel.reservation.model.Room;

public record RoomDto(
        String roomNumber,
        String category,
        int floor,
        int maxOccupancy,
        double pricePerNight,
        String description,
        String facilities,
        boolean available
) {
    public static RoomDto fromRoom(Room room) {
        return new RoomDto(
                room.getRoomNumber(),
                room.getCategory(),
                room.getFloor(),
                room.getMaxOccupancy(),
                room.getPricePerNight(),
                room.getDescription(),
                room.getFacilities(),
                room.isAvailable()
        );
    }
}
