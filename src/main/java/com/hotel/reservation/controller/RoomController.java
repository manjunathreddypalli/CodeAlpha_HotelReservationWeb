package com.hotel.reservation.controller;

import com.hotel.reservation.dto.RoomDto;
import com.hotel.reservation.service.HotelReservationService;
import com.hotel.reservation.service.ValidationUtil;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/rooms")
public class RoomController {
    private final HotelReservationService service;

    public RoomController(HotelReservationService service) {
        this.service = service;
    }

    @GetMapping
    public List<RoomDto> getAllRooms(@RequestParam(required = false) String category) throws SQLException {
        return service.getAllRooms(category).stream()
                .map(RoomDto::fromRoom)
                .toList();
    }

    @GetMapping("/available")
    public List<RoomDto> searchAvailableRooms(
            @RequestParam String checkIn,
            @RequestParam String checkOut,
            @RequestParam(required = false) String category) throws SQLException {
        LocalDate checkInDate = ValidationUtil.parseDate(checkIn, "Check-in Date");
        LocalDate checkOutDate = ValidationUtil.parseDate(checkOut, "Check-out Date");
        return service.searchAvailableRooms(checkInDate, checkOutDate, category).stream()
                .map(RoomDto::fromRoom)
                .toList();
    }
}
