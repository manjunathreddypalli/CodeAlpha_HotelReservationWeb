(() => {
    const state = {
        user: null,
        activeView: "home",
        availableBookingRooms: [],
        pendingBookingSelection: null,
        pendingPostAuthView: null,
        adminRoomsCache: []
    };

    function todayISO(offsetDays = 0) {
        const d = new Date();
        d.setDate(d.getDate() + offsetDays);
        const y = d.getFullYear();
        const m = String(d.getMonth() + 1).padStart(2, "0");
        const day = String(d.getDate()).padStart(2, "0");
        return `${y}-${m}-${day}`;
    }

    function formatCurrency(amount) {
        return "Rs. " + Number(amount || 0).toLocaleString("en-IN", {
            minimumFractionDigits: 2,
            maximumFractionDigits: 2
        });
    }

    function escapeHtml(value) {
        return String(value ?? "")
            .replaceAll("&", "&amp;")
            .replaceAll("<", "&lt;")
            .replaceAll(">", "&gt;")
            .replaceAll('"', "&quot;")
            .replaceAll("'", "&#39;");
    }

    function badgeFor(status) {
        const s = String(status || "").toUpperCase();
        if (s === "CONFIRMED" || s === "PAID" || s === "AVAILABLE" || s === "VERIFIED") {
            return `<span class="badge badge-success">${escapeHtml(status)}</span>`;
        }
        if (s === "CANCELLED" || s === "FAILED" || s === "OCCUPIED" || s === "UNAVAILABLE") {
            return `<span class="badge badge-danger">${escapeHtml(status)}</span>`;
        }
        if (s === "REFUNDED" || s === "PENDING") {
            return `<span class="badge badge-warning">${escapeHtml(status)}</span>`;
        }
        return `<span class="badge badge-info">${escapeHtml(status)}</span>`;
    }

    function showToast(message, type = "success") {
        const container = document.getElementById("toast-container");
        const toast = document.createElement("div");
        toast.className = `toast ${type === "error" ? "toast-error" : "toast-success"}`;
        toast.textContent = message;
        container.appendChild(toast);
        setTimeout(() => toast.remove(), 4500);
    }

    function openModal(title, htmlContent, footerButtonsHtml = null) {
        document.getElementById("modal-title").textContent = title;
        document.getElementById("modal-body").innerHTML = htmlContent;
        const footer = document.getElementById("modal-footer");
        footer.innerHTML = footerButtonsHtml || `<button id="modal-ok-btn" class="btn btn-primary">Close</button>`;
        const okBtn = document.getElementById("modal-ok-btn");
        if (okBtn) okBtn.addEventListener("click", closeModal);
        document.getElementById("modal-backdrop").classList.remove("hidden");
    }

    function closeModal() {
        document.getElementById("modal-backdrop").classList.add("hidden");
    }

    function isAdmin() {
        return state.user && state.user.authenticated && state.user.role === "ROLE_ADMIN";
    }

    function isAuthenticated() {
        return !!(state.user && state.user.authenticated);
    }

    function syncNavbarAuthState() {
        const authed = isAuthenticated();
        document.getElementById("nav-auth-btn").classList.toggle("hidden", authed);
        document.getElementById("nav-user-chip").classList.toggle("hidden", !authed);
        document.getElementById("nav-customer-dash").classList.toggle("hidden", !authed || isAdmin());
        document.getElementById("nav-admin-dash").classList.toggle("hidden", !isAdmin());
        document.getElementById("nav-history").classList.toggle("hidden", !authed);
        document.getElementById("nav-cancel").classList.toggle("hidden", !authed);

        if (authed) {
            const roleTag = isAdmin() ? "Admin" : "Guest";
            document.getElementById("nav-user-label").textContent = `${state.user.fullName} (${roleTag})`;
        }
    }

    function switchView(viewName) {
        const protectedViews = ["book", "customer-dashboard", "history", "cancel"];
        if (protectedViews.includes(viewName) && !isAuthenticated()) {
            state.pendingPostAuthView = viewName;
            showToast("Please sign in or create an account to continue.", "error");
            viewName = "auth";
        }
        if (viewName === "admin-dashboard") {
            if (!isAdmin()) {
                showToast("Administrator access required.", "error");
                viewName = isAuthenticated() ? "customer-dashboard" : "auth";
            }
        }

        state.activeView = viewName;
        document.querySelectorAll(".view").forEach(v => v.classList.remove("active"));
        const target = document.getElementById(`view-${viewName}`);
        if (target) target.classList.add("active");

        document.querySelectorAll(".nav-link").forEach(btn => {
            btn.classList.toggle("active", btn.dataset.view === viewName);
        });
        document.getElementById("nav-menu").classList.remove("open");

        if (viewName === "home") loadHomeSummary();
        if (viewName === "rooms") performRoomSearch();
        if (viewName === "3d") load3DView();
        if (viewName === "book") initBookingView();
        if (viewName === "customer-dashboard") loadCustomerDashboard();
        if (viewName === "admin-dashboard") loadAdminDashboard();
        if (viewName === "cancel") loadActiveCancelList();
        if (viewName === "history") loadHistory();
    }

    // --- Authentication Flows ---
    function showAuthSubform(mode) {
        const forms = ["login-form", "register-form", "reset-password-form", "force-change-pw-form"];
        forms.forEach(id => document.getElementById(id).classList.add("hidden"));
        document.getElementById("auth-tabs").classList.toggle("hidden", mode === "force-change-pw");

        if (mode === "login") {
            document.getElementById("login-form").classList.remove("hidden");
            setAuthTab("login");
        } else if (mode === "register") {
            document.getElementById("register-form").classList.remove("hidden");
            setAuthTab("register");
        } else if (mode === "reset") {
            document.getElementById("reset-password-form").classList.remove("hidden");
        } else if (mode === "force-change-pw") {
            document.getElementById("force-change-pw-form").classList.remove("hidden");
        }
    }

    function setAuthTab(tab) {
        document.querySelectorAll(".auth-tab").forEach(b => {
            b.classList.toggle("active", b.dataset.authTab === tab);
        });
    }

    async function handlePostAuthNavigation(sessionUser) {
        state.user = sessionUser;
        syncNavbarAuthState();

        if (state.pendingPostAuthView && sessionUser.role !== "ROLE_ADMIN") {
            const dest = state.pendingPostAuthView;
            state.pendingPostAuthView = null;
            switchView(dest);
            return;
        }

        state.pendingPostAuthView = null;
        switchView(sessionUser.role === "ROLE_ADMIN" ? "admin-dashboard" : "customer-dashboard");
    }

    // --- Home & Public Overview ---
    async function loadHomeSummary() {
        try {
            const stats = await Api.getPublicOverview();
            document.getElementById("home-live-summary").innerHTML = `
                <span><strong>${stats.totalRooms}</strong> Total Rooms</span>
                <span><strong>${stats.availableRooms}</strong> Available Today</span>
                <span><strong>${stats.bookedRooms}</strong> Occupied Today</span>
            `;
        } catch {
            // Retain static fallback text if backend not reachable
        }
    }

    // --- 3D Interactive Room Viewer ---
    async function load3DView(category = null) {
        const activeCat = category || (window.Room3DViewer ? window.Room3DViewer.activeCategory : "Standard Room");
        document.querySelectorAll(".viewer-cat-btn").forEach(b => {
            b.classList.toggle("active", b.dataset["3dCat"] === activeCat);
        });

        if (window.Room3DViewer) {
            const meta = window.Room3DViewer.loadCategory(activeCat) || window.Room3DViewer.getMeta(activeCat);
            window.Room3DViewer.resize();
            document.getElementById("viewer-3d-title").textContent = meta.title;
            document.getElementById("viewer-3d-highlights").innerHTML =
                meta.highlights.map(h => `<li>${escapeHtml(h)}</li>`).join("");
        }

        const listEl = document.getElementById("viewer-3d-room-list");
        try {
            const rooms = await Api.getAllRooms(activeCat);
            if (!rooms || rooms.length === 0) {
                listEl.innerHTML = `<p class="muted">No rooms found in ${escapeHtml(activeCat)}.</p>`;
                return;
            }
            listEl.innerHTML = rooms.map(r => `
                <div class="viewer-room-item">
                    <div>
                        <strong>Room ${escapeHtml(r.roomNumber)}</strong> &bull; Floor ${r.floor}<br>
                        <span class="muted">${formatCurrency(r.pricePerNight)}/night &bull; Max ${r.maxOccupancy} Guests</span>
                    </div>
                    <div class="btn-group">
                        ${badgeFor(r.available ? "Available" : "Occupied")}
                        <button class="btn btn-primary btn-sm book-room-shortcut"
                                data-room="${escapeHtml(r.roomNumber)}"
                                data-category="${escapeHtml(r.category)}"
                                data-checkin="${todayISO(0)}"
                                data-checkout="${todayISO(2)}">
                            Select &amp; Book
                        </button>
                    </div>
                </div>
            `).join("");
        } catch (err) {
            listEl.innerHTML = `<p class="muted">Unable to load rooms: ${escapeHtml(err.message)}</p>`;
        }
    }

    // --- Room Search ---
    async function performRoomSearch() {
        const checkIn = document.getElementById("search-checkin").value;
        const checkOut = document.getElementById("search-checkout").value;
        const category = document.getElementById("search-category").value;
        const keyword = document.getElementById("search-keyword").value.trim().toLowerCase();
        const banner = document.getElementById("rooms-status-banner");
        const grid = document.getElementById("rooms-grid");

        try {
            let rooms = await Api.searchAvailableRooms(checkIn, checkOut, category);
            if (keyword) {
                rooms = rooms.filter(r =>
                    r.roomNumber.toLowerCase().includes(keyword) ||
                    r.category.toLowerCase().includes(keyword) ||
                    r.facilities.toLowerCase().includes(keyword) ||
                    r.description.toLowerCase().includes(keyword)
                );
            }
            banner.textContent = `Showing ${rooms.length} available room(s) from ${checkIn} to ${checkOut} (${category}).`;
            renderRoomCards(rooms, true, checkIn, checkOut);
        } catch (err) {
            banner.textContent = err.message;
            grid.innerHTML = `<div class="card"><p class="muted">${escapeHtml(err.message)}</p></div>`;
            showToast(err.message, "error");
        }
    }

    async function showAllRooms() {
        const category = document.getElementById("search-category").value;
        const keyword = document.getElementById("search-keyword").value.trim().toLowerCase();
        const banner = document.getElementById("rooms-status-banner");

        try {
            let rooms = await Api.getAllRooms(category);
            if (keyword) {
                rooms = rooms.filter(r =>
                    r.roomNumber.toLowerCase().includes(keyword) ||
                    r.category.toLowerCase().includes(keyword) ||
                    r.facilities.toLowerCase().includes(keyword) ||
                    r.description.toLowerCase().includes(keyword)
                );
            }
            banner.textContent = `Showing all ${rooms.length} hotel room(s) (status reflects current occupancy/maintenance).`;
            renderRoomCards(rooms, false, document.getElementById("search-checkin").value, document.getElementById("search-checkout").value);
        } catch (err) {
            showToast(err.message, "error");
        }
    }

    function renderRoomCards(rooms, dateScopedAvailable, checkIn, checkOut) {
        const grid = document.getElementById("rooms-grid");
        if (!rooms || rooms.length === 0) {
            grid.innerHTML = `<div class="card"><p class="muted">No rooms matched your selected dates or filters.</p></div>`;
            return;
        }

        grid.innerHTML = rooms.map(r => {
            const statusText = dateScopedAvailable ? "Available" : (r.available ? "Available" : "Occupied");
            const facilities = r.facilities.split(",").map(f => `<span class="facility-chip">${escapeHtml(f.trim())}</span>`).join("");
            return `
                <article class="room-card">
                    <div class="room-card-top">
                        <div>
                            <div class="room-title">Room ${escapeHtml(r.roomNumber)}</div>
                            <div class="room-meta">${escapeHtml(r.category)} &bull; Floor ${r.floor} &bull; Max ${r.maxOccupancy} Guests</div>
                        </div>
                        ${badgeFor(statusText)}
                    </div>
                    <p class="room-desc">${escapeHtml(r.description)}</p>
                    <div class="room-facilities">${facilities}</div>
                    <div class="room-card-footer">
                        <div class="room-price"><strong>${formatCurrency(r.pricePerNight)}</strong> <span class="muted">/ night</span></div>
                        <button class="btn btn-primary btn-sm book-room-shortcut"
                                data-room="${escapeHtml(r.roomNumber)}"
                                data-category="${escapeHtml(r.category)}"
                                data-checkin="${escapeHtml(checkIn)}"
                                data-checkout="${escapeHtml(checkOut)}">
                            Book This Room
                        </button>
                    </div>
                </article>
            `;
        }).join("");
    }

    // --- Booking Flow ---
    async function initBookingView() {
        if (state.user && state.user.authenticated) {
            if (!document.getElementById("book-name").value) document.getElementById("book-name").value = state.user.fullName || "";
            if (!document.getElementById("book-phone").value) document.getElementById("book-phone").value = state.user.phone || "";
            if (!document.getElementById("book-email").value) document.getElementById("book-email").value = state.user.email || "";
        }

        let preselectRoom = null;
        if (state.pendingBookingSelection) {
            const sel = state.pendingBookingSelection;
            state.pendingBookingSelection = null;
            document.getElementById("book-checkin").value = sel.checkIn;
            document.getElementById("book-checkout").value = sel.checkOut;
            const catSelect = document.getElementById("book-category");
            if (sel.category === "Suite Room") {
                catSelect.value = "Executive Suite";
            } else {
                catSelect.value = sel.category;
            }
            preselectRoom = sel.roomNumber;
        }
        await loadBookingRooms(preselectRoom);
    }

    async function loadBookingRooms(preselectRoomNumber = null) {
        const checkIn = document.getElementById("book-checkin").value;
        const checkOut = document.getElementById("book-checkout").value;
        const category = document.getElementById("book-category").value;
        const select = document.getElementById("book-room");

        try {
            const rooms = await Api.searchAvailableRooms(checkIn, checkOut, category);
            state.availableBookingRooms = rooms;
            if (rooms.length === 0) {
                select.innerHTML = `<option value="">No rooms available for these dates</option>`;
            } else {
                select.innerHTML = rooms.map(r =>
                    `<option value="${escapeHtml(r.roomNumber)}">Room ${escapeHtml(r.roomNumber)} (${escapeHtml(r.category)}) - ${formatCurrency(r.pricePerNight)}/night</option>`
                ).join("");
                if (preselectRoomNumber && rooms.some(r => r.roomNumber === preselectRoomNumber)) {
                    select.value = preselectRoomNumber;
                }
            }
            updateBookingSummary();
        } catch (err) {
            state.availableBookingRooms = [];
            select.innerHTML = `<option value="">Fix dates to load rooms</option>`;
            document.getElementById("book-room-preview").textContent = err.message;
            updateBookingSummary();
        }
    }

    function updateBookingSummary() {
        const roomNo = document.getElementById("book-room").value;
        const room = state.availableBookingRooms.find(r => r.roomNumber === roomNo);
        const checkIn = document.getElementById("book-checkin").value;
        const checkOut = document.getElementById("book-checkout").value;

        let nights = 0;
        if (checkIn && checkOut) {
            const diffMs = new Date(checkOut) - new Date(checkIn);
            nights = Math.max(0, Math.round(diffMs / 86400000));
        }

        if (!room) {
            document.getElementById("fare-room").textContent = "None selected";
            document.getElementById("fare-rate").textContent = "Rs. 0.00";
            document.getElementById("fare-nights").textContent = nights;
            document.getElementById("fare-total").textContent = "Rs. 0.00";
            return;
        }

        const total = room.pricePerNight * nights;
        document.getElementById("fare-room").textContent = `Room ${room.roomNumber} (${room.category})`;
        document.getElementById("fare-rate").textContent = formatCurrency(room.pricePerNight);
        document.getElementById("fare-nights").textContent = `${nights} night${nights === 1 ? "" : "s"}`;
        document.getElementById("fare-total").textContent = formatCurrency(total);
        document.getElementById("book-room-preview").innerHTML = `
            <strong>Room ${escapeHtml(room.roomNumber)} &bull; ${escapeHtml(room.category)}</strong> (Floor ${room.floor}, Max ${room.maxOccupancy} Guests)<br>
            <span>${escapeHtml(room.description)}</span><br>
            <span class="muted">Facilities: ${escapeHtml(room.facilities)}</span>
        `;
    }

    function togglePaymentInputs() {
        const method = document.querySelector('input[name="paymentMethod"]:checked').value;
        const isUpi = method === "UPI";
        document.getElementById("upi-fields").classList.toggle("hidden", !isUpi);
        document.getElementById("card-fields").classList.toggle("hidden", isUpi);
    }

    async function handleBookingSubmit(e) {
        e.preventDefault();
        const method = document.querySelector('input[name="paymentMethod"]:checked').value;
        const payload = {
            customerName: document.getElementById("book-name").value.trim(),
            phone: document.getElementById("book-phone").value.trim(),
            email: document.getElementById("book-email").value.trim(),
            roomNumber: document.getElementById("book-room").value,
            checkInDate: document.getElementById("book-checkin").value,
            checkOutDate: document.getElementById("book-checkout").value,
            paymentMethod: method,
            accountOrCard: method === "UPI"
                ? document.getElementById("pay-upi").value.trim()
                : document.getElementById("pay-card").value.trim(),
            expiry: document.getElementById("pay-expiry").value.trim(),
            cvv: document.getElementById("pay-cvv").value.trim(),
            simulateFailure: document.getElementById("simulate-failure").checked
        };

        try {
            const res = await Api.createBooking(payload);
            showToast(`Booking confirmed! ID: ${res.bookingId}`, "success");
            openReceiptModal("Booking Confirmed!", res);
            await loadBookingRooms();
        } catch (err) {
            if (err.status === 402 && err.payload) {
                openModal("Simulated Payment Failed", `
                    <p><strong>Reason:</strong> ${escapeHtml(err.payload.message)}</p>
                    <p class="mt-16">Method: <strong>${escapeHtml(err.payload.paymentMethod)}</strong><br>
                    Amount: <strong>${formatCurrency(err.payload.totalAmount)}</strong><br>
                    Transaction Status: ${badgeFor("FAILED")}</p>
                    <p class="muted mt-16">No reservation was confirmed. Adjust payment details and try again.</p>
                `);
            }
            showToast(err.message, "error");
        }
    }

    // --- Customer Dashboard ---
    async function loadCustomerDashboard() {
        try {
            const data = await Api.getCustomerDashboard();
            document.getElementById("cust-welcome-title").textContent = `Welcome, ${data.customerName}`;
            document.getElementById("cust-stat-avail").textContent = data.availableRooms;
            document.getElementById("cust-stat-total-rooms").textContent = `Out of ${data.totalRooms} hotel rooms`;
            document.getElementById("cust-stat-active").textContent = data.activeReservations;
            document.getElementById("cust-stat-total").textContent = data.totalReservations;
            document.getElementById("cust-stat-spent").textContent = formatCurrency(data.totalSpent);

            document.getElementById("prof-name").value = state.user.fullName || "";
            document.getElementById("prof-email").value = state.user.email || "";
            document.getElementById("prof-phone").value = state.user.phone || "";

            const tbody = document.getElementById("cust-recent-body");
            if (!data.recentReservations || data.recentReservations.length === 0) {
                tbody.innerHTML = `<tr><td colspan="6" class="empty-cell">You have no reservations yet. Book your first stay!</td></tr>`;
                return;
            }
            tbody.innerHTML = data.recentReservations.map(r => `
                <tr>
                    <td><strong>${escapeHtml(r.bookingId)}</strong></td>
                    <td>Room ${escapeHtml(r.room.roomNumber)}</td>
                    <td>${escapeHtml(r.checkInDate)} → ${escapeHtml(r.checkOutDate)}</td>
                    <td>${formatCurrency(r.totalAmount)}</td>
                    <td>${badgeFor(r.bookingStatus)}</td>
                    <td>
                        <div class="btn-group">
                            <button class="btn btn-outline btn-sm view-receipt-btn" data-id="${escapeHtml(r.bookingId)}">Receipt</button>
                            ${r.bookingStatus === "CONFIRMED"
                                ? `<button class="btn btn-danger btn-sm select-cancel-btn" data-id="${escapeHtml(r.bookingId)}">Cancel</button>`
                                : ""}
                        </div>
                    </td>
                </tr>
            `).join("");
        } catch (err) {
            showToast(err.message, "error");
        }
    }

    // --- Admin Dashboard ---
    async function loadAdminDashboard() {
        const pwBanner = document.getElementById("adm-temp-pw-banner");
        if (pwBanner) {
            pwBanner.classList.toggle("hidden", !(state.user && state.user.mustChangePassword));
        }
        try {
            const data = await Api.getAdminDashboard();
            document.getElementById("adm-total-rooms").textContent = data.totalRooms;
            document.getElementById("adm-avail-rooms").textContent = data.availableRooms;
            document.getElementById("adm-occ-rooms").textContent = data.occupiedRooms;
            document.getElementById("adm-total-customers").textContent = data.totalCustomers;
            document.getElementById("adm-total-res").textContent = data.totalReservations;
            document.getElementById("adm-revenue").textContent = formatCurrency(data.totalRevenue);

            await Promise.all([
                loadAdminRooms(),
                loadAdminReservations(),
                loadAdminCustomers(),
                loadAdminPayments(),
                loadAdminReports()
            ]);
        } catch (err) {
            showToast(err.message, "error");
        }
    }

    async function loadAdminRooms() {
        const rooms = await Api.adminGetRooms();
        state.adminRoomsCache = rooms;
        document.getElementById("adm-rooms-body").innerHTML = rooms.map(r => `
            <tr>
                <td><strong>${escapeHtml(r.roomNumber)}</strong> (F${r.floor})</td>
                <td>${escapeHtml(r.category)}</td>
                <td>${formatCurrency(r.pricePerNight)}</td>
                <td>${badgeFor(r.available ? "Available" : "Unavailable")}</td>
                <td>
                    <div class="btn-group">
                        <button class="btn btn-outline btn-sm adm-edit-room-btn" data-room="${escapeHtml(r.roomNumber)}">Edit</button>
                        <button class="btn btn-secondary btn-sm adm-toggle-avail-btn" data-room="${escapeHtml(r.roomNumber)}" data-avail="${r.available}">
                            ${r.available ? "Block" : "Unblock"}
                        </button>
                        <button class="btn btn-danger btn-sm adm-del-room-btn" data-room="${escapeHtml(r.roomNumber)}">Delete</button>
                    </div>
                </td>
            </tr>
        `).join("");
    }

    async function loadAdminReservations() {
        const kw = document.getElementById("adm-res-search").value.trim();
        const list = await Api.adminListReservations(kw, "All");
        const tbody = document.getElementById("adm-res-body");
        if (!list.length) {
            tbody.innerHTML = `<tr><td colspan="8" class="empty-cell">No reservations found.</td></tr>`;
            return;
        }
        tbody.innerHTML = list.map(r => `
            <tr>
                <td><strong>${escapeHtml(r.bookingId)}</strong></td>
                <td>${escapeHtml(r.customer.name)}<br><small class="muted">${escapeHtml(r.customer.phone)}</small></td>
                <td>Room ${escapeHtml(r.room.roomNumber)}</td>
                <td>${escapeHtml(r.checkInDate)} → ${escapeHtml(r.checkOutDate)}</td>
                <td>${formatCurrency(r.totalAmount)}</td>
                <td>${badgeFor(r.paymentStatus)}</td>
                <td>${badgeFor(r.bookingStatus)}</td>
                <td>
                    <div class="btn-group">
                        <button class="btn btn-outline btn-sm view-receipt-btn" data-id="${escapeHtml(r.bookingId)}">Details</button>
                        ${r.bookingStatus === "CONFIRMED"
                            ? `<button class="btn btn-danger btn-sm select-cancel-btn" data-id="${escapeHtml(r.bookingId)}">Cancel</button>`
                            : ""}
                    </div>
                </td>
            </tr>
        `).join("");
    }

    async function loadAdminCustomers() {
        const list = await Api.adminListCustomers();
        const tbody = document.getElementById("adm-cust-body");
        if (!list.length) {
            tbody.innerHTML = `<tr><td colspan="7" class="empty-cell">No registered customers yet.</td></tr>`;
            return;
        }
        tbody.innerHTML = list.map(c => `
            <tr>
                <td>#${c.userId}</td>
                <td><strong>${escapeHtml(c.fullName)}</strong></td>
                <td>${escapeHtml(c.email || "-")}</td>
                <td>${escapeHtml(c.phone || "-")}</td>
                <td>${badgeFor(c.verified ? "VERIFIED" : "PENDING")}</td>
                <td>${c.bookingCount}</td>
                <td>${formatCurrency(c.totalSpent)}</td>
            </tr>
        `).join("");
    }

    async function loadAdminPayments() {
        const list = await Api.adminListPayments();
        const tbody = document.getElementById("adm-pay-body");
        if (!list.length) {
            tbody.innerHTML = `<tr><td colspan="7" class="empty-cell">No payment records found.</td></tr>`;
            return;
        }
        tbody.innerHTML = list.map(p => `
            <tr>
                <td><strong>${escapeHtml(p.paymentId)}</strong></td>
                <td>${escapeHtml(p.bookingId)}</td>
                <td>${escapeHtml(p.paymentMethod)}</td>
                <td>${escapeHtml(p.paymentDetails)}</td>
                <td>${formatCurrency(p.amount)}</td>
                <td>${badgeFor(p.status)}</td>
                <td>${escapeHtml(p.transactionDate)}</td>
            </tr>
        `).join("");
    }

    async function loadAdminReports() {
        const rows = await Api.adminGetReports();
        document.getElementById("adm-reports-body").innerHTML = rows.map(r => `
            <tr>
                <td><strong>${escapeHtml(r.category)}</strong></td>
                <td>${r.totalBookings}</td>
                <td>${r.confirmedBookings}</td>
                <td>${r.cancelledBookings}</td>
                <td><strong>${formatCurrency(r.revenue)}</strong></td>
            </tr>
        `).join("");
    }

    // --- Cancellation & History ---
    async function lookupBookingForCancel(bookingId) {
        const panel = document.getElementById("cancel-detail-panel");
        try {
            const r = await Api.getBooking(bookingId);
            const isConfirmed = r.bookingStatus === "CONFIRMED";
            panel.classList.remove("hidden");
            panel.innerHTML = `
                <div class="detail-grid">
                    <div class="detail-item"><span>Booking ID</span><strong>${escapeHtml(r.bookingId)}</strong></div>
                    <div class="detail-item"><span>Guest Name</span><strong>${escapeHtml(r.customer.name)}</strong></div>
                    <div class="detail-item"><span>Contact</span><strong>${escapeHtml(r.customer.phone)} | ${escapeHtml(r.customer.email)}</strong></div>
                    <div class="detail-item"><span>Room</span><strong>Room ${escapeHtml(r.room.roomNumber)} (${escapeHtml(r.room.category)})</strong></div>
                    <div class="detail-item"><span>Stay Dates</span><strong>${escapeHtml(r.checkInDate)} to ${escapeHtml(r.checkOutDate)} (${r.numberOfNights} nights)</strong></div>
                    <div class="detail-item"><span>Total &amp; Status</span><strong>${formatCurrency(r.totalAmount)}</strong> &nbsp; ${badgeFor(r.bookingStatus)} ${badgeFor(r.paymentStatus)}</div>
                </div>
                <div class="btn-group">
                    ${isConfirmed
                        ? `<button id="confirm-cancel-btn" class="btn btn-danger">Cancel Reservation &amp; Issue Refund</button>`
                        : `<span class="muted">This reservation is already cancelled (${escapeHtml(r.paymentStatus)}).</span>`}
                </div>
            `;
            const cancelBtn = document.getElementById("confirm-cancel-btn");
            if (cancelBtn) cancelBtn.addEventListener("click", () => confirmAndCancelBooking(r.bookingId));
        } catch (err) {
            panel.classList.add("hidden");
            showToast(err.message, "error");
        }
    }

    function confirmAndCancelBooking(bookingId) {
        openModal(
            "Confirm Cancellation",
            `<p>Cancel reservation <strong>${escapeHtml(bookingId)}</strong>? Room availability will be restored immediately and payment marked <strong>REFUNDED</strong>.</p>`,
            `<button id="modal-dismiss-btn" class="btn btn-outline">Keep Booking</button>
             <button id="modal-confirm-cancel-btn" class="btn btn-danger">Yes, Cancel Reservation</button>`
        );
        document.getElementById("modal-dismiss-btn").addEventListener("click", closeModal);
        document.getElementById("modal-confirm-cancel-btn").addEventListener("click", async () => {
            try {
                const res = await Api.cancelBooking(bookingId);
                closeModal();
                showToast(`Reservation ${res.bookingId} cancelled & refunded.`, "success");
                openReceiptModal("Cancellation Confirmed", res);
                await lookupBookingForCancel(res.bookingId);
                await loadActiveCancelList();
            } catch (err) {
                closeModal();
                showToast(err.message, "error");
            }
        });
    }

    async function loadActiveCancelList() {
        try {
            const list = await Api.listBookings("", "CONFIRMED");
            const tbody = document.getElementById("cancel-active-body");
            if (!list || list.length === 0) {
                tbody.innerHTML = `<tr><td colspan="9" class="empty-cell">No active confirmed reservations found.</td></tr>`;
                return;
            }
            tbody.innerHTML = list.map(r => `
                <tr>
                    <td><strong>${escapeHtml(r.bookingId)}</strong></td>
                    <td>${escapeHtml(r.customer.name)}</td>
                    <td>${escapeHtml(r.customer.phone)}</td>
                    <td>Room ${escapeHtml(r.room.roomNumber)}</td>
                    <td>${escapeHtml(r.room.category)}</td>
                    <td>${escapeHtml(r.checkInDate)}</td>
                    <td>${escapeHtml(r.checkOutDate)}</td>
                    <td>${formatCurrency(r.totalAmount)}</td>
                    <td><button class="btn btn-secondary btn-sm select-cancel-btn" data-id="${escapeHtml(r.bookingId)}">Manage</button></td>
                </tr>
            `).join("");
        } catch (err) {
            showToast(err.message, "error");
        }
    }

    async function loadHistory() {
        const keyword = document.getElementById("history-keyword").value.trim();
        const status = document.getElementById("history-status").value;
        try {
            const list = await Api.listBookings(keyword, status);
            const tbody = document.getElementById("history-table-body");
            if (!list || list.length === 0) {
                tbody.innerHTML = `<tr><td colspan="10" class="empty-cell">No matching reservation records found.</td></tr>`;
                return;
            }
            tbody.innerHTML = list.map(r => `
                <tr>
                    <td><strong>${escapeHtml(r.bookingId)}</strong></td>
                    <td>${escapeHtml(r.customer.name)}</td>
                    <td>${escapeHtml(r.customer.phone)}<br><small class="muted">${escapeHtml(r.customer.email)}</small></td>
                    <td>Room ${escapeHtml(r.room.roomNumber)}<br><small class="muted">${escapeHtml(r.room.category)}</small></td>
                    <td>${escapeHtml(r.checkInDate)}<br><small class="muted">to ${escapeHtml(r.checkOutDate)}</small></td>
                    <td>${r.numberOfNights}</td>
                    <td>${formatCurrency(r.totalAmount)}</td>
                    <td>${escapeHtml(r.paymentMethod)}<br>${badgeFor(r.paymentStatus)}</td>
                    <td>${badgeFor(r.bookingStatus)}</td>
                    <td>
                        <div class="btn-group">
                            <button class="btn btn-outline btn-sm view-receipt-btn" data-id="${escapeHtml(r.bookingId)}">Receipt</button>
                            ${r.bookingStatus === "CONFIRMED"
                                ? `<button class="btn btn-danger btn-sm select-cancel-btn" data-id="${escapeHtml(r.bookingId)}">Cancel</button>`
                                : ""}
                        </div>
                    </td>
                </tr>
            `).join("");
        } catch (err) {
            showToast(err.message, "error");
        }
    }

    function openReceiptModal(title, r) {
        openModal(title, `
            <table class="receipt-table">
                <tr><td>Booking ID</td><td>${escapeHtml(r.bookingId)}</td></tr>
                <tr><td>Booking Status</td><td>${badgeFor(r.bookingStatus)}</td></tr>
                <tr><td>Customer Name</td><td>${escapeHtml(r.customer.name)}</td></tr>
                <tr><td>Phone Number</td><td>${escapeHtml(r.customer.phone)}</td></tr>
                <tr><td>Email Address</td><td>${escapeHtml(r.customer.email)}</td></tr>
                <tr><td>Room</td><td>Room ${escapeHtml(r.room.roomNumber)} (${escapeHtml(r.room.category)}, Floor ${r.room.floor})</td></tr>
                <tr><td>Stay Dates</td><td>${escapeHtml(r.checkInDate)} to ${escapeHtml(r.checkOutDate)} (${r.numberOfNights} night${r.numberOfNights === 1 ? "" : "s"})</td></tr>
                <tr><td>Total Amount</td><td>${formatCurrency(r.totalAmount)}</td></tr>
                <tr><td>Payment Method</td><td>${escapeHtml(r.paymentMethod)} (${escapeHtml(r.paymentDetails || "-")})</td></tr>
                <tr><td>Payment ID</td><td>${escapeHtml(r.paymentId || "-")}</td></tr>
                <tr><td>Payment Status</td><td>${badgeFor(r.paymentStatus)}</td></tr>
                <tr><td>Created At</td><td>${escapeHtml(r.createdAt || r.transactionDate || "-")}</td></tr>
            </table>
        `);
    }

    function initEvents() {
        const t0 = todayISO(0);
        const t2 = todayISO(2);
        ["home-checkin", "search-checkin", "book-checkin"].forEach(id => {
            document.getElementById(id).value = t0;
            document.getElementById(id).min = t0;
        });
        ["home-checkout", "search-checkout", "book-checkout"].forEach(id => {
            document.getElementById(id).value = t2;
            document.getElementById(id).min = todayISO(1);
        });

        document.querySelectorAll("[data-view]").forEach(el => {
            el.addEventListener("click", e => {
                e.preventDefault();
                if (el.dataset.view === "auth") showAuthSubform("login");
                switchView(el.dataset.view);
            });
        });

        document.querySelectorAll("[data-goto]").forEach(el => {
            el.addEventListener("click", () => switchView(el.dataset.goto));
        });

        document.getElementById("nav-toggle").addEventListener("click", () => {
            document.getElementById("nav-menu").classList.toggle("open");
        });

        // Auth tabs & forms
        document.querySelectorAll(".auth-tab").forEach(btn => {
            btn.addEventListener("click", () => showAuthSubform(btn.dataset.authTab));
        });

        document.getElementById("login-form").addEventListener("submit", async e => {
            e.preventDefault();
            try {
                const session = await Api.login({
                    identifier: document.getElementById("login-identifier").value.trim(),
                    password: document.getElementById("login-password").value,
                    rememberMe: document.getElementById("login-remember").checked
                });
                showToast(`Signed in as ${session.fullName}`, "success");
                await handlePostAuthNavigation(session);
            } catch (err) {
                showToast(err.message, "error");
            }
        });

        document.getElementById("register-form").addEventListener("submit", async e => {
            e.preventDefault();
            const password = document.getElementById("reg-password").value;
            const confirmPassword = document.getElementById("reg-confirm-password").value;
            if (password !== confirmPassword) {
                showToast("Password and Confirm Password do not match.", "error");
                return;
            }
            try {
                const session = await Api.register({
                    fullName: document.getElementById("reg-name").value.trim(),
                    email: document.getElementById("reg-email").value.trim(),
                    phone: document.getElementById("reg-phone").value.trim(),
                    password,
                    confirmPassword
                });
                document.getElementById("register-form").reset();
                showToast(`Account created! Welcome, ${session.fullName}.`, "success");
                await handlePostAuthNavigation(session);
            } catch (err) {
                showToast(err.message, "error");
            }
        });

        document.getElementById("goto-forgot-btn").addEventListener("click", () => showAuthSubform("reset"));
        document.getElementById("forgot-back-btn").addEventListener("click", () => showAuthSubform("login"));

        document.getElementById("reset-password-form").addEventListener("submit", async e => {
            e.preventDefault();
            const newPassword = document.getElementById("reset-new-password").value;
            const confirmPassword = document.getElementById("reset-confirm-password").value;
            if (newPassword !== confirmPassword) {
                showToast("New password and confirm password do not match.", "error");
                return;
            }
            try {
                const res = await Api.resetPassword({
                    email: document.getElementById("reset-email").value.trim(),
                    phone: document.getElementById("reset-phone").value.trim(),
                    newPassword,
                    confirmPassword
                });
                document.getElementById("reset-password-form").reset();
                showToast(res.message, "success");
                showAuthSubform("login");
            } catch (err) {
                showToast(err.message, "error");
            }
        });

        document.getElementById("force-change-pw-form").addEventListener("submit", async e => {
            e.preventDefault();
            try {
                const updated = await Api.changePassword({
                    currentPassword: document.getElementById("force-current-pw").value,
                    newPassword: document.getElementById("force-new-pw").value
                });
                document.getElementById("force-change-pw-form").reset();
                showToast("Password updated! Welcome to the Admin Dashboard.", "success");
                await handlePostAuthNavigation(updated);
            } catch (err) {
                showToast(err.message, "error");
            }
        });

        document.getElementById("nav-logout-btn").addEventListener("click", async () => {
            try {
                await Api.logout();
            } catch { /* ignore */ }
            state.user = null;
            state.pendingPostAuthView = null;
            syncNavbarAuthState();
            showToast("Logged out successfully.", "success");
            switchView("home");
        });

        // Customer profile & password forms
        document.getElementById("profile-form").addEventListener("submit", async e => {
            e.preventDefault();
            try {
                const updated = await Api.updateProfile({
                    fullName: document.getElementById("prof-name").value.trim(),
                    email: document.getElementById("prof-email").value.trim(),
                    phone: document.getElementById("prof-phone").value.trim()
                });
                state.user = updated;
                syncNavbarAuthState();
                document.getElementById("cust-welcome-title").textContent = `Welcome, ${updated.fullName}`;
                showToast("Profile updated successfully.", "success");
            } catch (err) {
                showToast(err.message, "error");
            }
        });

        document.getElementById("cust-change-pw-form").addEventListener("submit", async e => {
            e.preventDefault();
            try {
                await Api.changePassword({
                    currentPassword: document.getElementById("cust-old-pw").value,
                    newPassword: document.getElementById("cust-new-pw").value
                });
                document.getElementById("cust-change-pw-form").reset();
                showToast("Password changed successfully.", "success");
            } catch (err) {
                showToast(err.message, "error");
            }
        });

        // Home search & shortcuts
        document.getElementById("home-search-form").addEventListener("submit", e => {
            e.preventDefault();
            document.getElementById("search-checkin").value = document.getElementById("home-checkin").value;
            document.getElementById("search-checkout").value = document.getElementById("home-checkout").value;
            document.getElementById("search-category").value = document.getElementById("home-category").value;
            switchView("rooms");
        });

        document.querySelectorAll(".home-cat-btn").forEach(btn => {
            btn.addEventListener("click", () => {
                document.getElementById("search-category").value = btn.dataset.category;
                switchView("rooms");
            });
        });

        document.querySelectorAll(".home-3d-btn").forEach(btn => {
            btn.addEventListener("click", () => {
                switchView("3d");
                load3DView(btn.dataset.category);
            });
        });

        // 3D Viewer controls
        document.querySelectorAll(".viewer-cat-btn").forEach(btn => {
            btn.addEventListener("click", () => load3DView(btn.dataset["3dCat"]));
        });
        document.getElementById("btn-3d-zoom-in").addEventListener("click", () => window.Room3DViewer.zoom(0.84));
        document.getElementById("btn-3d-zoom-out").addEventListener("click", () => window.Room3DViewer.zoom(1.18));
        document.getElementById("btn-3d-reset").addEventListener("click", () => window.Room3DViewer.resetCamera());
        document.getElementById("btn-3d-rotate").addEventListener("click", e => {
            const on = window.Room3DViewer.toggleAutoRotate();
            e.target.textContent = `Auto-Rotate: ${on ? "ON" : "OFF"}`;
        });

        // Room Search
        document.getElementById("rooms-search-form").addEventListener("submit", e => {
            e.preventDefault();
            performRoomSearch();
        });
        document.getElementById("show-all-rooms-btn").addEventListener("click", showAllRooms);

        // Booking
        ["book-checkin", "book-checkout", "book-category"].forEach(id => {
            document.getElementById(id).addEventListener("change", () => loadBookingRooms());
        });
        document.getElementById("book-room").addEventListener("change", updateBookingSummary);
        document.querySelectorAll('input[name="paymentMethod"]').forEach(rb => {
            rb.addEventListener("change", togglePaymentInputs);
        });
        document.getElementById("booking-form").addEventListener("submit", handleBookingSubmit);
        document.getElementById("book-reset-btn").addEventListener("click", () => {
            document.getElementById("booking-form").reset();
            document.getElementById("book-checkin").value = todayISO(0);
            document.getElementById("book-checkout").value = todayISO(2);
            togglePaymentInputs();
            loadBookingRooms();
        });

        // Admin Tabs & Actions
        document.querySelectorAll(".admin-tab").forEach(tab => {
            tab.addEventListener("click", () => {
                document.querySelectorAll(".admin-tab").forEach(t => t.classList.remove("active"));
                tab.classList.add("active");
                document.querySelectorAll(".admin-pane").forEach(p => p.classList.add("hidden"));
                document.getElementById(`admin-pane-${tab.dataset.adminTab}`).classList.remove("hidden");
            });
        });

        document.getElementById("admin-refresh-btn").addEventListener("click", loadAdminDashboard);
        const openAdmPwBtn = document.getElementById("adm-open-change-pw-btn");
        if (openAdmPwBtn) {
            openAdmPwBtn.addEventListener("click", () => {
                showAuthSubform("force-change-pw");
                switchView("auth");
            });
        }
        document.getElementById("adm-res-filter-btn").addEventListener("click", loadAdminReservations);

        document.getElementById("adm-room-form").addEventListener("submit", async e => {
            e.preventDefault();
            const roomNo = document.getElementById("adm-rm-no").value.trim();
            const payload = {
                roomNumber: roomNo,
                category: document.getElementById("adm-rm-cat").value,
                floor: Number(document.getElementById("adm-rm-floor").value),
                pricePerNight: Number(document.getElementById("adm-rm-price").value),
                description: document.getElementById("adm-rm-desc").value.trim(),
                facilities: document.getElementById("adm-rm-fac").value.trim(),
                available: document.getElementById("adm-rm-avail").checked
            };
            const exists = state.adminRoomsCache.some(r => r.roomNumber === roomNo);
            try {
                if (exists) {
                    await Api.adminUpdateRoom(roomNo, payload);
                    showToast(`Room ${roomNo} updated.`, "success");
                } else {
                    await Api.adminAddRoom(payload);
                    showToast(`Room ${roomNo} added.`, "success");
                }
                document.getElementById("adm-room-form").reset();
                document.getElementById("adm-rm-no").readOnly = false;
                await loadAdminDashboard();
            } catch (err) {
                showToast(err.message, "error");
            }
        });

        document.getElementById("adm-rm-reset-btn").addEventListener("click", () => {
            document.getElementById("adm-room-form").reset();
            document.getElementById("adm-rm-no").readOnly = false;
        });

        document.getElementById("adm-provision-form").addEventListener("submit", async e => {
            e.preventDefault();
            try {
                const res = await Api.adminProvisionAdmin({
                    fullName: document.getElementById("prov-name").value.trim(),
                    email: document.getElementById("prov-email").value.trim(),
                    tempPassword: document.getElementById("prov-pw").value
                });
                document.getElementById("adm-provision-form").reset();
                showToast(`Admin account created for ${res.email}.`, "success");
            } catch (err) {
                showToast(err.message, "error");
            }
        });

        // Cancel & History
        document.getElementById("cancel-lookup-form").addEventListener("submit", e => {
            e.preventDefault();
            lookupBookingForCancel(document.getElementById("cancel-booking-id").value.trim());
        });
        document.getElementById("cancel-refresh-btn").addEventListener("click", loadActiveCancelList);

        document.getElementById("history-filter-form").addEventListener("submit", e => {
            e.preventDefault();
            loadHistory();
        });
        document.getElementById("history-reset-btn").addEventListener("click", () => {
            document.getElementById("history-keyword").value = "";
            document.getElementById("history-status").value = "All";
            loadHistory();
        });

        // Modal close
        document.getElementById("modal-close-btn").addEventListener("click", closeModal);
        document.getElementById("modal-backdrop").addEventListener("click", e => {
            if (e.target.id === "modal-backdrop") closeModal();
        });

        // Delegated dynamic actions
        document.body.addEventListener("click", async e => {
            const bookShortcut = e.target.closest(".book-room-shortcut");
            if (bookShortcut) {
                state.pendingBookingSelection = {
                    roomNumber: bookShortcut.dataset.room,
                    category: bookShortcut.dataset.category,
                    checkIn: bookShortcut.dataset.checkin,
                    checkOut: bookShortcut.dataset.checkout
                };
                switchView("book");
                return;
            }

            const receiptBtn = e.target.closest(".view-receipt-btn");
            if (receiptBtn) {
                try {
                    const r = await Api.getBooking(receiptBtn.dataset.id);
                    openReceiptModal(`Reservation Receipt - ${r.bookingId}`, r);
                } catch (err) {
                    showToast(err.message, "error");
                }
                return;
            }

            const cancelSelectBtn = e.target.closest(".select-cancel-btn");
            if (cancelSelectBtn) {
                const bid = cancelSelectBtn.dataset.id;
                document.getElementById("cancel-booking-id").value = bid;
                switchView("cancel");
                await lookupBookingForCancel(bid);
                return;
            }

            const editRoomBtn = e.target.closest(".adm-edit-room-btn");
            if (editRoomBtn) {
                const room = state.adminRoomsCache.find(r => r.roomNumber === editRoomBtn.dataset.room);
                if (room) {
                    document.getElementById("adm-rm-no").value = room.roomNumber;
                    document.getElementById("adm-rm-no").readOnly = true;
                    document.getElementById("adm-rm-cat").value = room.category === "Suite Room" ? "Executive Suite" : room.category;
                    document.getElementById("adm-rm-floor").value = room.floor;
                    document.getElementById("adm-rm-price").value = room.pricePerNight;
                    document.getElementById("adm-rm-desc").value = room.description;
                    document.getElementById("adm-rm-fac").value = room.facilities;
                    document.getElementById("adm-rm-avail").checked = room.available;
                }
                return;
            }

            const toggleAvailBtn = e.target.closest(".adm-toggle-avail-btn");
            if (toggleAvailBtn) {
                const currentlyAvail = toggleAvailBtn.dataset.avail === "true";
                try {
                    await Api.adminToggleRoomAvailability(toggleAvailBtn.dataset.room, !currentlyAvail);
                    showToast(`Room ${toggleAvailBtn.dataset.room} updated.`, "success");
                    await loadAdminDashboard();
                } catch (err) {
                    showToast(err.message, "error");
                }
                return;
            }

            const delRoomBtn = e.target.closest(".adm-del-room-btn");
            if (delRoomBtn) {
                try {
                    await Api.adminDeleteRoom(delRoomBtn.dataset.room);
                    showToast(`Room ${delRoomBtn.dataset.room} deleted.`, "success");
                    await loadAdminDashboard();
                } catch (err) {
                    showToast(err.message, "error");
                }
            }
        });
    }

    document.addEventListener("DOMContentLoaded", async () => {
        initEvents();
        try {
            const me = await Api.getCurrentUser();
            state.user = me && me.authenticated ? me : null;
        } catch {
            state.user = null;
        }
        syncNavbarAuthState();
        await loadHomeSummary();
    });
})();
