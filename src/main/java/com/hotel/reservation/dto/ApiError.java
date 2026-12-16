package com.hotel.reservation.dto;

import java.time.LocalDateTime;

public record ApiError(
        int status,
        String error,
        String message,
        String timestamp
) {
    public static ApiError of(int status, String error, String message) {
        return new ApiError(status, error, message, LocalDateTime.now().toString());
    }
}
