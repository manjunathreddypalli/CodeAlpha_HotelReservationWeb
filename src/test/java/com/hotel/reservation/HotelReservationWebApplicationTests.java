package com.hotel.reservation;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.File;
import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.database.path=data/hotel_reservation_web_test.db"
})
class HotelReservationWebApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @AfterAll
    static void cleanupTestDb() {
        for (String suffix : new String[]{"", "-wal", "-shm"}) {
            File f = new File("data/hotel_reservation_web_test.db" + suffix);
            if (f.exists()) {
                f.delete();
            }
        }
    }

    @Test
    void fullAuth3dBookingCancellationAndAdminFlowWithoutOtp() throws Exception {
        LocalDate today = LocalDate.now();
        LocalDate checkOut = today.plusDays(3);

        // 1. Static assets, 3D GLB models, and public rooms endpoints
        mockMvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
        mockMvc.perform(get("/index.html")).andExpect(status().isOk()).andExpect(content().string(containsString("Grand Horizon")));
        mockMvc.perform(get("/models/standard-room.glb")).andExpect(status().isOk());
        mockMvc.perform(get("/models/deluxe-room.glb")).andExpect(status().isOk());
        mockMvc.perform(get("/models/executive-suite.glb")).andExpect(status().isOk());
        mockMvc.perform(get("/api/rooms")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(12)));

        // 2. Unauthenticated protected endpoints reject with 401
        mockMvc.perform(get("/api/bookings")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/dashboard")).andExpect(status().isUnauthorized());

        // 3. Mismatched confirmPassword is rejected with 400
        String mismatchRegJson = """
                {
                  "fullName": "Priya Nair",
                  "email": "priya@example.com",
                  "phone": "9876543210",
                  "password": "Password123",
                  "confirmPassword": "DifferentPassword"
                }
                """;
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mismatchRegJson))
                .andExpect(status().isBadRequest());

        // 4. Direct Customer Registration creates SQLite account immediately with ROLE_CUSTOMER
        String validRegJson = """
                {
                  "fullName": "Priya Nair",
                  "email": "priya@example.com",
                  "phone": "9876543210",
                  "password": "Password123",
                  "confirmPassword": "Password123",
                  "role": "ROLE_ADMIN"
                }
                """;
        MvcResult regRes = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRegJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authenticated", is(true)))
                .andExpect(jsonPath("$.role", is("ROLE_CUSTOMER")))
                .andReturn();

        MockHttpSession customerSession = (MockHttpSession) regRes.getRequest().getSession(false);
        assertNotNull(customerSession);

        // Duplicate registration rejected with 409 Conflict
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRegJson))
                .andExpect(status().isConflict());

        // Customer cannot access Admin endpoints (403 Forbidden)
        mockMvc.perform(get("/api/admin/dashboard").session(customerSession))
                .andExpect(status().isForbidden());

        // 5. Customer login with Email and with Phone
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"priya@example.com\",\"password\":\"Password123\",\"rememberMe\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("ROLE_CUSTOMER")));

        MvcResult phoneLoginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"9876543210\",\"password\":\"Password123\",\"rememberMe\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("ROLE_CUSTOMER")))
                .andReturn();
        MockHttpSession phoneSession = (MockHttpSession) phoneLoginRes.getRequest().getSession(false);

        // 6. Customer Reset Password flow (email + phone verification without OTP)
        String resetJson = """
                {
                  "email": "priya@example.com",
                  "phone": "9876543210",
                  "newPassword": "NewPassword456",
                  "confirmPassword": "NewPassword456"
                }
                """;
        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resetJson))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"priya@example.com\",\"password\":\"NewPassword456\",\"rememberMe\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("ROLE_CUSTOMER")));

        // 7. Customer creates booking & prevents double booking
        String bookingPayload = """
                {
                  "customerName": "Priya Nair",
                  "phone": "9876543210",
                  "email": "priya@example.com",
                  "roomNumber": "201",
                  "checkInDate": "%s",
                  "checkOutDate": "%s",
                  "paymentMethod": "UPI",
                  "accountOrCard": "priya@okicici",
                  "simulateFailure": false
                }
                """.formatted(today, checkOut);

        MvcResult bookRes = mockMvc.perform(post("/api/bookings")
                        .session(phoneSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookingStatus", is("CONFIRMED")))
                .andExpect(jsonPath("$.paymentStatus", is("PAID")))
                .andReturn();

        String bookingId = objectMapper.readTree(bookRes.getResponse().getContentAsString()).get("bookingId").asText();

        mockMvc.perform(post("/api/bookings")
                        .session(phoneSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingPayload))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/bookings/" + bookingId + "/cancel").session(phoneSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus", is("CANCELLED")))
                .andExpect(jsonPath("$.paymentStatus", is("REFUNDED")));

        // 8. Admin Login -> immediate access to Admin Dashboard + optional password change -> Admin CRUD
        MvcResult adminLoginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"admin@grandhorizon.com\",\"password\":\"GHAdmin@2026!\",\"rememberMe\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("ROLE_ADMIN")))
                .andExpect(jsonPath("$.mustChangePassword", is(true)))
                .andReturn();

        MockHttpSession adminSession = (MockHttpSession) adminLoginRes.getRequest().getSession(false);

        mockMvc.perform(get("/api/admin/dashboard").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRooms", is(12)))
                .andExpect(jsonPath("$.totalCustomers", is(1)))
                .andExpect(jsonPath("$.totalReservations", is(1)));

        mockMvc.perform(post("/api/auth/change-password")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"GHAdmin@2026!\",\"newPassword\":\"AdminStrong#2026\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword", is(false)));

        String newRoomJson = """
                {
                  "roomNumber": "305",
                  "category": "Executive Suite",
                  "floor": 3,
                  "pricePerNight": 9500,
                  "description": "Skyline suite with private terrace.",
                  "facilities": "Separate Bedroom, Living Room, Large Windows, Luxury Bathroom",
                  "available": true
                }
                """;
        mockMvc.perform(post("/api/admin/rooms")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newRoomJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roomNumber", is("305")));

        mockMvc.perform(put("/api/admin/rooms/305")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newRoomJson.replace("9500", "9800")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pricePerNight", is(9800.0)));

        mockMvc.perform(patch("/api/admin/rooms/305/availability")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"available\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available", is(false)));

        mockMvc.perform(delete("/api/admin/rooms/305").session(adminSession))
                .andExpect(status().isOk());
    }
}
