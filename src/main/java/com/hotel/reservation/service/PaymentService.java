package com.hotel.reservation.service;

import com.hotel.reservation.model.Payment;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Service
public class PaymentService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter TS_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static class PaymentResult {
        private final boolean success;
        private final String message;
        private final Payment payment;

        public PaymentResult(boolean success, String message, Payment payment) {
            this.success = success;
            this.message = message;
            this.payment = payment;
        }

        public boolean isSuccess() {
            return success;
        }

        public String getMessage() {
            return message;
        }

        public Payment getPayment() {
            return payment;
        }
    }

    public PaymentResult processPayment(String bookingId, double amount, String paymentMethod,
                                        String accountOrCard, String expiry, String cvv,
                                        boolean simulateFailure) {
        String maskedDetails = ValidationUtil.validateAndMaskPaymentDetails(
                paymentMethod, accountOrCard, expiry, cvv);

        String paymentId = generatePaymentId();
        String now = LocalDateTime.now().format(TS_FORMAT);

        boolean declinedByTestInput = isTestDeclineInput(paymentMethod, accountOrCard);
        if (simulateFailure || declinedByTestInput) {
            Payment failedPayment = new Payment(
                    paymentId, bookingId, amount, paymentMethod, maskedDetails, "FAILED", now);
            String reason = simulateFailure
                    ? "Simulated payment decline triggered (Test Mode)."
                    : "Transaction declined by simulated bank/UPI provider.";
            return new PaymentResult(false, reason, failedPayment);
        }

        Payment successPayment = new Payment(
                paymentId, bookingId, amount, paymentMethod, maskedDetails, "PAID", now);
        return new PaymentResult(true,
                "Simulated payment of Rs. " + String.format("%.2f", amount) + " succeeded via " + paymentMethod
                        + " (Txn ID: " + paymentId + ").",
                successPayment);
    }

    private boolean isTestDeclineInput(String paymentMethod, String accountOrCard) {
        if (accountOrCard == null) {
            return false;
        }
        String trimmed = accountOrCard.trim();
        if ("UPI".equalsIgnoreCase(paymentMethod)) {
            return trimmed.toLowerCase().startsWith("fail@");
        }
        String digits = trimmed.replaceAll("[\\s-]", "");
        return digits.endsWith("0000");
    }

    private String generatePaymentId() {
        int code = 100000 + RANDOM.nextInt(900000);
        return "PAY-" + code;
    }
}
