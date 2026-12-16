package com.hotel.reservation.model;

public final class RoomFactory {
    private RoomFactory() {
    }

    public static Room createRoom(String category, String roomNumber, int floor,
                                  double pricePerNight, String description,
                                  String facilities, boolean available) {
        if (DeluxeRoom.CATEGORY.equalsIgnoreCase(category)) {
            return new DeluxeRoom(roomNumber, floor, pricePerNight, description, facilities, available);
        } else if (SuiteRoom.EXECUTIVE_CATEGORY.equalsIgnoreCase(category)) {
            return new SuiteRoom(roomNumber, floor, pricePerNight, description, facilities, available, SuiteRoom.EXECUTIVE_CATEGORY);
        } else if (SuiteRoom.CATEGORY.equalsIgnoreCase(category)) {
            return new SuiteRoom(roomNumber, floor, pricePerNight, description, facilities, available, SuiteRoom.CATEGORY);
        } else {
            return new StandardRoom(roomNumber, floor, pricePerNight, description, facilities, available);
        }
    }
}
