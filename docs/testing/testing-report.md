# QueueLess – Testing & Final Regression Report

This document distinguishes **verified automated tests** (executed directly against Maven and Vite) from **manual end-to-end verification**.

---

## 1. Automated Regression Test Results

Executed separately in every module via `mvn clean test package` (backend) and `npm run build` (frontend) with **zero failures, zero errors, and zero skipped tests**.

### Backend Modules (`mvn clean test package`)

Backend integration tests run under Spring's `test` profile with an isolated H2 in-memory database (`MODE=MySQL`, `ddl-auto: create-drop`) and Eureka discovery disabled cleanly. `StaffQueueServiceLockOrderingTest` runs as a fast JUnit 5 + Mockito unit test verifying lock-acquisition order before MySQL/H2 transaction locking.

| Module | Test Class(es) | Run | Passed | Failed | Errors | Skipped | Build Status | Time |
| --- | --- | :---: | :---: | :---: | :---: | :---: | --- | --- |
| `eureka-server` | `EurekaServerApplicationTests` | 1 | 1 | 0 | 0 | 0 | `BUILD SUCCESS` | 14.029 s |
| `auth-user-service` | `AuthAndUserIntegrationTests` | 11 | 11 | 0 | 0 | 0 | `BUILD SUCCESS` | 18.878 s |
| `appointment-service` | `AppointmentServiceIntegrationTests` (47) + `StaffQueueServiceLockOrderingTest` (2) | 49 | 49 | 0 | 0 | 0 | `BUILD SUCCESS` | 23.932 s |
| `api-gateway` | `ApiGatewayApplicationTests` | 6 | 6 | 0 | 0 | 0 | `BUILD SUCCESS` | 17.000 s |
| **Total Backend** | **5 Test Classes** | **67** | **67** | **0** | **0** | **0** | **All 4 Passed** | — |

### Frontend Production Build (`npm run build`)

- Tooling: `vite v6.4.6` (`react 18.3.1`, `react-router-dom 7.1.1`, `axios 1.7.9`, `lucide-react`)
- Result: `✓ 1676 modules transformed.`, `✓ built in 3.35s`, exit code `0` (`dist/index.html`, CSS, and JS bundles emitted cleanly with 0 errors and 0 warnings).

---

## 2. Key Automated Coverage Areas

### `eureka-server` (1 test)
- Application context & embedded Eureka server bootstrap verification.

### `auth-user-service` (11 tests)
- User registration, duplicate email `409 Conflict`, BCrypt hashing, `CUSTOMER` default role enforcement (ignoring requested `ADMIN`/`STAFF` role on signup).
- Login JWT claims (`userId`, `email`, `role`) and `HttpOnly` `queueless_token` cookie issuance.
- Invalid credentials, tampered JWT rejection, expired JWT rejection.
- `/api/users/me` read/update, `ADMIN`-only `/api/users` enforcement (denying `CUSTOMER` and `STAFF`), and `POST /api/auth/logout` cookie clearing.

### `api-gateway` (6 tests)
- Route forwarding via MockWebServer / discovery stubs for `/api/auth/**`, `/api/users/**`, `/api/services/**`, `/api/appointments/**`, `/api/staff/appointments/**`, `/api/staff/queue/call-next`, `/api/notifications/**`, `/api/admin/services`, `/api/admin/queue/summary`, and `/api/admin/analytics/reports`.
- CORS preflight (`http://localhost:5173`) and `404` JSON error handling for unknown routes.

### `appointment-service` (49 tests)
- **Service Catalog & Booking**: Admin service CRUD & status toggle, public active service filtering, valid booking + past date/time rejection + inactive service rejection.
- **Automatic Token Generation**: Sequential numbering per `(serviceId, appointmentDate)`, cross-service/cross-date independence, concurrent booking duplicate-free sequencing, cancelled token preservation, and legacy appointments without tokens.
- **Customer Ownership & Cancellation**: Cross-customer `403 Forbidden` isolation, completed appointment/completed token cancellation rejection (`400 Bad Request`), `COMPLETED` MySQL/API status filter accuracy.
- **Staff Appointment Confirmation Gate**: `BOOKED` appointments excluded from `Call Next`, skipping `BOOKED` to call `CONFIRMED`, confirming `BOOKED` unlocks calling, `CUSTOMER` `403 Forbidden` on confirmation.
- **Single-Counter Protection & Locking Order**: Preventing second `Call Next` (`409 Conflict`) while a token is `CALLED` or `SERVING`, blocking direct status bypass, unlocking counter upon completion or cancellation, service/date independence, concurrent `Call Next` allowing exactly 1 caller (`409` for the second), `QueueCounter` initialization on pre-existing rows, and Mockito `InOrder` proof that `existsByServiceIdAndAppointmentDate` runs before `REQUIRES_NEW` insert and `FOR UPDATE` lock.
- **Customer Live Queue & Estimated Waiting Time (EWT)**: `BOOKED` ("Awaiting staff confirmation"), 0/1/multiple ahead, `CALLED` and `SERVING` elapsed subtraction, zero-clamping on overdue visits, invalid future timestamp fallback, historical average duration calculation excluding `CANCELLED`/corrupt durations, insufficient-sample fallback (`ServiceOffering.durationMinutes`), dynamic EWT drop upon completion/cancellation, and privacy (`customerId` omitted).
- **Notifications, Admin Monitoring & Analytics**: Lifecycle notification creation (`TOKEN_CALLED`, `TOKEN_SERVING`, `APPOINTMENT_COMPLETED`, `APPOINTMENT_CANCELLED`), deduplication, unread counts, mark read/all read, admin read-only KPI accuracy, privacy-safe token table, analytics date/service aggregation, and JWT tamper/malformed/expired security checks across endpoints.

---

## 3. Automated vs. Manual Testing Scope

- **Automated Tests (67/67 backend + frontend `npm run build`)**: Verified inside this repository after final code changes using H2 in-memory MySQL-compatibility mode (`ddl-auto: create-drop`), MockMvc, and WebTestClient.
- **Manual End-to-End Verification**: Because automated suites run against H2 and MockMvc rather than the persistent local MySQL 8 multi-process cluster, live browser/MySQL end-to-end verification (Eureka + Gateway + Auth + Appointment + MySQL + React) is documented below as manual testing. Prior to final documentation, the EWT main workflow was manually verified against running local services.

---

## 4. Manual End-to-End Verification Checklist

1. **Startup & Discovery**: Start `eureka-server`, `auth-user-service`, `appointment-service`, `api-gateway`, and `frontend`; verify all 3 backend services are `UP` at `http://localhost:8761`.
2. **Auth Flow**: Register a `CUSTOMER` at `http://localhost:5173/register`, log in at `/login`, confirm role-based redirect to `/dashboard/customer`, and refresh page to verify `HttpOnly` cookie session persistence.
3. **Booking & Token**: Browse `/services`, book 2 appointments on `/appointments/book`, verify unique references (`QL-...`), sequential tokens (`#001`, `#002`), and `BOOKED` + `WAITING` state on `/appointments`.
4. **Confirmation & Single-Counter Flow (Staff)**: Log in as `STAFF`, confirm `#001` and `#002` at `/staff/appointments` or `/staff/queue`, click **Call Next Token** at `/staff/queue` -> verify `#001` becomes `CALLED` and the button disables (`Counter Busy (#001)`).
5. **EWT & Notifications (Customer)**: In Customer `/queue`, verify `#001` displays **Proceed to counter** and `#002` displays **Counter Status: Token Called** with calculated EWT. Verify unread badge and `TOKEN_CALLED` notification at `/notifications`.
6. **Serving, Completion & Cancellation Guard**: Have Staff click **Start Serving** (`SERVING`) -> **Mark Completed** (`COMPLETED`) for `#001`. Verify `#001` moves to the customer `COMPLETED` filter, Cancel is blocked on `/appointments/:id` (and returns HTTP `400` if called via API), and `#002` updates to Confirmed Ahead = `0`.
7. **Admin Portal**: Log in as `ADMIN`, create/edit/toggle a service at `/admin/services`, review appointments at `/admin/appointments`, monitor read-only live queues at `/admin/queue`, and generate reports at `/admin/analytics`.
