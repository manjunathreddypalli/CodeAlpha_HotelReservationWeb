package com.hotel.reservation.model;

public class StandardRoom extends Room {
    public static final String CATEGORY = "Standard Room";

    public StandardRoom(String roomNumber, int floor, double pricePerNight,
                        String description, String facilities, boolean available) {
        super(roomNumber, floor, pricePerNight, description, facilities, available);
    }

    @Override
    public String getCategory() {
        return CATEGORY;
    }

    @Override
    public int getMaxOccupancy() {
        return 2;
    }
}
