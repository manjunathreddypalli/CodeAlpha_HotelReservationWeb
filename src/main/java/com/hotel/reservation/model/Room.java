package com.hotel.reservation.model;

/**
 * Abstract base class representing a hotel room.
 * Preserves OOP Abstraction, Encapsulation, Inheritance, and Polymorphism from the desktop project.
 */
public abstract class Room {
    private String roomNumber;
    private int floor;
    private double pricePerNight;
    private String description;
    private String facilities;
    private boolean available;

    public Room(String roomNumber, int floor, double pricePerNight,
                String description, String facilities, boolean available) {
        this.roomNumber = roomNumber;
        this.floor = floor;
        this.pricePerNight = pricePerNight;
        this.description = description;
        this.facilities = facilities;
        this.available = available;
    }

    public abstract String getCategory();

    public abstract int getMaxOccupancy();

    public double calculatePrice(long nights) {
        if (nights <= 0) {
            return 0.0;
        }
        return pricePerNight * nights;
    }

    public String getRoomSummary() {
        return String.format("Room %s (%s) - Floor %d | Rs. %.2f/night | Max %d Guests",
                roomNumber, getCategory(), floor, pricePerNight, getMaxOccupancy());
    }

    public String getRoomNumber() {
        return roomNumber;
    }

    public void setRoomNumber(String roomNumber) {
        this.roomNumber = roomNumber;
    }

    public int getFloor() {
        return floor;
    }

    public void setFloor(int floor) {
        this.floor = floor;
    }

    public double getPricePerNight() {
        return pricePerNight;
    }

    public void setPricePerNight(double pricePerNight) {
        this.pricePerNight = pricePerNight;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getFacilities() {
        return facilities;
    }

    public void setFacilities(String facilities) {
        this.facilities = facilities;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }
}
