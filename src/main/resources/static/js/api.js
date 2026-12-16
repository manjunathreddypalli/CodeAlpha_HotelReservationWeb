const Api = {
    async request(url, options = {}) {
        const response = await fetch(url, {
            credentials: "same-origin",
            headers: { "Content-Type": "application/json", ...(options.headers || {}) },
            ...options
        });

        const text = await response.text();
        let data = null;
        if (text) {
            try {
                data = JSON.parse(text);
            } catch {
                data = { message: text };
            }
        }

        if (!response.ok) {
            const err = new Error((data && data.message) || `Request failed (${response.status})`);
            err.status = response.status;
            err.payload = data;
            throw err;
        }

        return data;
    },

    // Public & Rooms
    getPublicOverview() {
        return this.request("/api/public/overview");
    },

    getAllRooms(category = "") {
        const params = new URLSearchParams();
        if (category && category !== "All Categories") params.set("category", category);
        const qs = params.toString();
        return this.request(`/api/rooms${qs ? "?" + qs : ""}`);
    },

    searchAvailableRooms(checkIn, checkOut, category = "") {
        const params = new URLSearchParams({ checkIn, checkOut });
        if (category && category !== "All Categories") params.set("category", category);
        return this.request(`/api/rooms/available?${params.toString()}`);
    },

    // Authentication & Profile
    getCurrentUser() {
        return this.request("/api/auth/me");
    },

    register(payload) {
        return this.request("/api/auth/register", { method: "POST", body: JSON.stringify(payload) });
    },

    login(payload) {
        return this.request("/api/auth/login", { method: "POST", body: JSON.stringify(payload) });
    },

    resetPassword(payload) {
        return this.request("/api/auth/reset-password", { method: "POST", body: JSON.stringify(payload) });
    },

    changePassword(payload) {
        return this.request("/api/auth/change-password", { method: "POST", body: JSON.stringify(payload) });
    },

    logout() {
        return this.request("/api/auth/logout", { method: "POST" });
    },

    updateProfile(payload) {
        return this.request("/api/profile", { method: "PUT", body: JSON.stringify(payload) });
    },

    // Customer Dashboard & Bookings
    getCustomerDashboard() {
        return this.request("/api/customer/dashboard");
    },

    createBooking(payload) {
        return this.request("/api/bookings", { method: "POST", body: JSON.stringify(payload) });
    },

    listBookings(keyword = "", status = "All") {
        const params = new URLSearchParams();
        if (keyword) params.set("keyword", keyword);
        if (status && status !== "All") params.set("status", status);
        const qs = params.toString();
        return this.request(`/api/bookings${qs ? "?" + qs : ""}`);
    },

    getBooking(bookingId) {
        return this.request(`/api/bookings/${encodeURIComponent(bookingId)}`);
    },

    cancelBooking(bookingId) {
        return this.request(`/api/bookings/${encodeURIComponent(bookingId)}/cancel`, { method: "POST" });
    },

    // Admin APIs
    getAdminDashboard() {
        return this.request("/api/admin/dashboard");
    },

    adminGetRooms() {
        return this.request("/api/admin/rooms");
    },

    adminAddRoom(payload) {
        return this.request("/api/admin/rooms", { method: "POST", body: JSON.stringify(payload) });
    },

    adminUpdateRoom(roomNumber, payload) {
        return this.request(`/api/admin/rooms/${encodeURIComponent(roomNumber)}`, {
            method: "PUT",
            body: JSON.stringify(payload)
        });
    },

    adminToggleRoomAvailability(roomNumber, available) {
        return this.request(`/api/admin/rooms/${encodeURIComponent(roomNumber)}/availability`, {
            method: "PATCH",
            body: JSON.stringify({ available })
        });
    },

    adminDeleteRoom(roomNumber) {
        return this.request(`/api/admin/rooms/${encodeURIComponent(roomNumber)}`, { method: "DELETE" });
    },

    adminListReservations(keyword = "", status = "All") {
        const params = new URLSearchParams();
        if (keyword) params.set("keyword", keyword);
        if (status && status !== "All") params.set("status", status);
        const qs = params.toString();
        return this.request(`/api/admin/reservations${qs ? "?" + qs : ""}`);
    },

    adminListCustomers() {
        return this.request("/api/admin/customers");
    },

    adminListPayments() {
        return this.request("/api/admin/payments");
    },

    adminGetReports() {
        return this.request("/api/admin/reports");
    },

    adminProvisionAdmin(payload) {
        return this.request("/api/admin/admins", { method: "POST", body: JSON.stringify(payload) });
    }
};
window.Api = Api;
