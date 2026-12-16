package com.hotel.reservation.model;

public class SuiteRoom extends Room {
    public static final String CATEGORY = "Suite Room";
    public static final String EXECUTIVE_CATEGORY = "Executive Suite";

    private final String categoryLabel;

    public SuiteRoom(String roomNumber, int floor, double pricePerNight,
                     String description, String facilities, boolean available) {
        this(roomNumber, floor, pricePerNight, description, facilities, available, CATEGORY);
    }

    public SuiteRoom(String roomNumber, int floor, double pricePerNight,
                     String description, String facilities, boolean available, String categoryLabel) {
        super(roomNumber, floor, pricePerNight, description, facilities, available);
        this.categoryLabel = (categoryLabel == null || categoryLabel.isBlank()) ? CATEGORY : categoryLabel;
    }

    @Override
    public String getCategory() {
        return categoryLabel;
    }

    @Override
    public int getMaxOccupancy() {
        return 4;
    }
}
