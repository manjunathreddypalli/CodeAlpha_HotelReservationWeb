package com.hotel.reservation.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.regex.Pattern;

public final class ValidationUtil {
    private static final Pattern NAME_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z .'-]{1,79}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^(\\+?\\d{1,3}[- ]?)?\\d{10}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern UPI_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{2,}@[A-Za-z0-9.-]{2,}$");

    private ValidationUtil() {
    }

    public static void validateCustomer(String name, String phone, String email) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Customer name is required.");
        }
        if (!NAME_PATTERN.matcher(name.trim()).matches()) {
            throw new IllegalArgumentException("Enter a valid customer name (letters and spaces only, min 2 characters).");
        }

        if (phone == null || phone.isBlank()) {
            throw new IllegalArgumentException("Phone number is required.");
        }
        String cleanPhone = phone.trim().replaceAll("\\s+", "");
        if (!PHONE_PATTERN.matcher(cleanPhone).matches()) {
            throw new IllegalArgumentException("Enter a valid 10-digit phone number.");
        }

        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email address is required.");
        }
        if (!EMAIL_PATTERN.matcher(email.trim()).matches()) {
            throw new IllegalArgumentException("Enter a valid email address (e.g., guest@example.com).");
        }
    }

    public static LocalDate parseDate(String dateText, String fieldLabel) {
        if (dateText == null || dateText.isBlank()) {
            throw new IllegalArgumentException(fieldLabel + " is required (YYYY-MM-DD).");
        }
        try {
            return LocalDate.parse(dateText.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(fieldLabel + " must be in YYYY-MM-DD format.");
        }
    }

    public static void validateDates(LocalDate checkIn, LocalDate checkOut) {
        if (checkIn == null || checkOut == null) {
            throw new IllegalArgumentException("Check-in and Check-out dates are required.");
        }
        if (checkIn.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Check-in date cannot be in the past.");
        }
        if (!checkOut.isAfter(checkIn)) {
            throw new IllegalArgumentException("Check-out date must be after Check-in date (minimum 1 night).");
        }
        long nights = ChronoUnit.DAYS.between(checkIn, checkOut);
        if (nights > 90) {
            throw new IllegalArgumentException("Maximum booking duration is 90 nights.");
        }
    }

    public static String validateAndMaskPaymentDetails(String paymentMethod, String accountOrCard,
                                                       String expiry, String cvv) {
        if (paymentMethod == null || paymentMethod.isBlank()) {
            throw new IllegalArgumentException("Please select a payment method.");
        }

        if ("UPI".equalsIgnoreCase(paymentMethod)) {
            if (accountOrCard == null || !UPI_PATTERN.matcher(accountOrCard.trim()).matches()) {
                throw new IllegalArgumentException("Enter a valid UPI ID (e.g., guest@oksbi).");
            }
            return accountOrCard.trim();
        }

        if ("Credit Card".equalsIgnoreCase(paymentMethod) || "Debit Card".equalsIgnoreCase(paymentMethod)) {
            String digits = accountOrCard == null ? "" : accountOrCard.replaceAll("[\\s-]", "");
            if (!digits.matches("\\d{16}")) {
                throw new IllegalArgumentException("Enter a valid 16-digit card number.");
            }
            if (expiry == null || !expiry.trim().matches("(0[1-9]|1[0-2])/\\d{2}")) {
                throw new IllegalArgumentException("Enter card expiry in MM/YY format.");
            }
            if (cvv == null || !cvv.trim().matches("\\d{3}")) {
                throw new IllegalArgumentException("Enter a valid 3-digit CVV.");
            }
            String last4 = digits.substring(12);
            return "**** **** **** " + last4 + " (Exp " + expiry.trim() + ")";
        }

        throw new IllegalArgumentException("Unsupported payment method: " + paymentMethod);
    }
}
