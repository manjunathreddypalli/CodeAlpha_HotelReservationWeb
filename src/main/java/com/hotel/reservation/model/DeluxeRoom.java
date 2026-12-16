package com.hotel.reservation.model;

public class DeluxeRoom extends Room {
    public static final String CATEGORY = "Deluxe Room";

    public DeluxeRoom(String roomNumber, int floor, double pricePerNight,
                      String description, String facilities, boolean available) {
        super(roomNumber, floor, pricePerNight, description, facilities, available);
    }

    @Override
    public String getCategory() {
        return CATEGORY;
    }

    @Override
    public int getMaxOccupancy() {
        return 3;
    }
}
