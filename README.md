# Hotel Reservation System — Grand Horizon Web Edition (`HotelReservationWeb`)

A full-stack **Spring Boot + Spring Security + SQLite + Three.js** hotel reservation web application built alongside the existing Java Swing desktop application (`HotelReservationSystem`).

- Runs locally at **`http://localhost:8081`**
- Uses a dedicated SQLite database (`data/hotel_reservation_web.db`), preserving existing desktop and web records
- Includes **Maven Wrapper (`mvnw.cmd` / `mvnw`)** and **`run.ps1` / `run.bat`**

---

## Implemented Features

1. **Unified Authentication & Security (Spring Security + BCrypt)**
   - Single **Sign In / Create Account** flow for all accounts (no role selector or separate Admin/Customer login buttons).
   - **Customer Registration**: Full Name, Email Address, 10-digit Phone Number, Password, Confirm Password → creates the customer account directly in SQLite with `ROLE_CUSTOMER` and BCrypt-hashed password.
   - **Login**: Email Address or Phone Number + Password, Remember Session, Forgot/Reset Password, Login Attempt Rate Limiting (5 failed attempts → 5-minute lock), and Logout.
   - Roles are resolved strictly from the SQLite `roles` and `users` tables; public registration cannot assign administrator privileges.

2. **Initial Administrator Provisioning**
   - Automatically provisioned on startup (only if no `ROLE_ADMIN` exists yet):
     - **Email**: `admin@grandhorizon.com`
     - **Temporary Password**: `GHAdmin@2026!`
   - Enforces a **mandatory password change** on first login before accessing any `/api/admin/**` endpoint.

3. **Customer & Admin Dashboards**
   - **Customer Dashboard**: Welcome banner, room availability overview, personal bookings, cancellation according to booking rules, booking history/receipts, and profile/password management.
   - **Admin Dashboard**: Live stats (**Total Rooms**, **Available Rooms**, **Occupied Rooms**, **Total Customers**, **Total Reservations**, **Confirmed Revenue**), Room CRUD + availability toggle, Reservation management, Customer list, Payment records, Category booking reports, and additional Admin provisioning.

4. **Interactive 3D Room Visualization (`Three.js` + `.glb`)**
   - Real binary glTF 2.0 (`.glb`) 3D room models served from `static/models/`:
     - `standard-room.glb` (King-size bed, TV, work desk, attached bathroom)
     - `deluxe-room.glb` (Premium king-size bed, sofa, balcony, spacious interior, premium bathroom)
     - `executive-suite.glb` (Separate bedroom, living room, large windows, luxury jacuzzi bathroom)
   - Mouse-based orbit rotation, scroll/button zoom, camera reset, auto-rotate toggle, live room prices/availability, and one-click **Select & Book**.

---

## Database Schema (`data/hotel_reservation_web.db`)

Preserves existing `rooms`, `customers`, `reservations`, `payments` tables and includes:
- `roles` (`role_id`, `name`)
- `users` (`user_id`, `full_name`, `email`, `phone`, `password_hash`, `role_id`, `verified`, `must_change_password`, `failed_login_attempts`, `locked_until`, `created_at`)

---

## How to Run

### PowerShell (Windows)
```powershell
cd "HotelReservationSystem\HotelReservationWeb"
.\run.ps1
```
Then open **`http://localhost:8081`** in Google Chrome.

### Run Automated Tests
```powershell
cd "HotelReservationSystem\HotelReservationWeb"
$env:JAVA_HOME = "C:\Program Files\Java\jdk-25"
.\mvnw.cmd test
```
