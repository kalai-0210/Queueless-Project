# QueueLess – Feature Documentation

This guide explains how every core QueueLess capability works across the backend microservices, database, and React UI.

---

## 1. Appointment Booking & Cancellation

- **Implementation**: `AppointmentService`, `AppointmentController`, `BookAppointmentPage.jsx`, `MyAppointmentsPage.jsx`, `AppointmentDetailsPage.jsx`.
- **Booking Rules**:
  - Restricted to authenticated `CUSTOMER` accounts; `customerId` is always taken from the verified JWT `userId` claim.
  - Rejects inactive or non-existent services, past appointment dates, and past `preferredTime` slots on the current date.
  - Generates a unique reference in the format `QL-YYYYMMDD-XXXXXX` and initializes status to `AppointmentStatus.BOOKED`.
- **Cancellation Rules**:
  - Allowed for the owning `CUSTOMER`, `STAFF`, or `ADMIN` via `PATCH /api/appointments/{id}/cancel` (with `PESSIMISTIC_WRITE` row locking).
  - Enforces a strict terminal guard: appointments that are already `COMPLETED` or `CANCELLED`, or linked to a `COMPLETED` `QueueToken`, return `400 Bad Request` and cannot be cancelled or altered.
  - Valid cancellation sets `Appointment.status = CANCELLED`, transitions any non-completed linked `QueueToken` to `CANCELLED`, and records an `APPOINTMENT_CANCELLED` notification.

---

## 2. Automatic Token Generation

- **Implementation**: `AppointmentService.allocateTokenForAppointment(...)`, `QueueToken`, `QueueTokenRepository`.
- When a booking succeeds, `AppointmentService` locks the parent `ServiceOffering` row (`findByIdForUpdate`) inside the booking transaction and allocates the next sequence number (`COALESCE(MAX(sequenceNumber), 0) + 1`) scoped independently to `(service_id, appointment_date)`.
- Formats sequence numbers as zero-padded strings (`001`, `002`, `003`, ...).
- Database unique constraints (`uk_queue_tokens_service_date_seq`, `uk_queue_tokens_service_date_number`, `uk_queue_tokens_appointment`) guarantee zero duplicates under concurrent bookings.
- Cancelled tokens keep their numbers and are never reused. Viewing or refreshing appointments never allocates extra tokens.

---

## 3. Mandatory Staff Appointment Confirmation

- **Implementation**: `StaffAppointmentController`, `AppointmentService.updateAppointmentStatusForStaff(...)`, `QueueTokenRepository.findEligibleWaitingTokensForUpdate(...)`, `StaffAppointmentsPage.jsx`, `StaffLiveQueuePage.jsx`.
- Newly booked appointments start as `BOOKED` with their `QueueToken` in `WAITING`.
- `BOOKED` appointments are excluded from `Call Next Token`; `QueueTokenRepository.findEligibleWaitingTokensForUpdate` selects only tokens where `t.status = WAITING` **and** `t.appointment.status = CONFIRMED`, ordered by `sequenceNumber ASC`.
- Staff (or Admin) confirm `BOOKED` appointments via `PATCH /api/staff/appointments/{id}/status` (`CONFIRMED`) either from the **Staff Appointments Desk** (including the **Awaiting Confirmation** filter) or directly inline from the **Awaiting Confirmation (Booked)** section in **Staff Live Queue**.
- Customers receive `403 Forbidden` if attempting to confirm appointments.

---

## 4. Staff Live Queue Management

- **Implementation**: `StaffQueueController`, `StaffQueueService`, `StaffLiveQueuePage.jsx`.
- Staff selects an active service and appointment date (`GET /api/staff/queue?serviceId=&date=`) and views tokens grouped cleanly into:
  - `Currently Serving` (`SERVING`)
  - `Called Tokens` (`CALLED`)
  - `Confirmed Waiting Queue` (`WAITING` + `CONFIRMED`, eligible for Call Next)
  - `Awaiting Confirmation (Booked)` (`WAITING` + `BOOKED`, confirmable inline)
  - `Completed Tokens` (`COMPLETED`)
  - `Cancelled Tokens` (`CANCELLED`)
- Allowed token lifecycle transitions enforced in `StaffQueueService`:
  - `WAITING` -> `CALLED` (only via `POST /api/staff/queue/call-next` and only for `CONFIRMED` appointments)
  - `CALLED` -> `SERVING`
  - `SERVING` -> `COMPLETED` (also synchronizes linked `Appointment.status = COMPLETED`)
  - `WAITING` / `CALLED` / `SERVING` -> `CANCELLED` (also synchronizes linked `Appointment.status = CANCELLED`)
  - `COMPLETED` and `CANCELLED` are strictly terminal and cannot return to the active queue.
- Also surfaces active `SERVING` tokens across counters on `DashboardPlaceholderPage.jsx` via `GET /api/staff/queue/serving`.

---

## 5. Single-Counter Concurrency Protection

- **Implementation**: `QueueCounter`, `QueueCounterRepository`, `QueueCounterCoordinator`, `StaffQueueService`, `QueueConflictException`, `GlobalExceptionHandler`.
- Enforces **at most one active token (`CALLED` or `SERVING`) per `(serviceId, appointmentDate)`** counter:
  1. `StaffQueueService.acquireServiceDateCounterLock(serviceId, date)` first checks `queueCounterRepository.existsByServiceIdAndAppointmentDate(serviceId, date)` using a **non-locking** query so the outer transaction never holds an InnoDB `FOR UPDATE` gap lock across a nested transaction.
  2. If no coordination record exists yet for `(serviceId, date)`, `QueueCounterCoordinator.createCounterIfAbsent(serviceId, date)` inserts it inside `Propagation.REQUIRES_NEW` (concurrent initializers safely catch `DataIntegrityViolationException`).
  3. The outer transaction then acquires a `LockModeType.PESSIMISTIC_WRITE` row lock (`findByServiceIdAndAppointmentDateForUpdate`) on that `(serviceId, date)` row—serializing operations for that counter without blocking other services or other appointment dates.
  4. `callNextToken` checks `findActiveCounterTokensForUpdate` (`CALLED` or `SERVING`); if any active token exists, it throws `QueueConflictException` (**HTTP `409 Conflict`**: `"Another customer is already being served or has been called for this service and date."`).
  5. Direct `PATCH /api/staff/queue/tokens/{id}/status` calls are guarded against both bypassing `Call Next Token` and introducing a second active counter token.
- In `StaffLiveQueuePage.jsx`, when a token is `CALLED` or `SERVING`, the **Call Next Token** button disables (`Counter Busy (#...)`), explains which token occupies the counter, and immediately syncs on HTTP `409 Conflict`.

---

## 6. Customer Live Queue Tracking

- **Implementation**: `CustomerQueueController`, `CustomerQueueService`, `CustomerLiveQueuePage.jsx`.
- Endpoints:
  - `GET /api/appointments/my/queue`: Returns active (`WAITING`, `CALLED`, `SERVING`) tokens belonging exclusively to the authenticated customer (`BOOKED`/`COMPLETED`/`CANCELLED` appointments handled safely).
  - `GET /api/appointments/{appointmentId}/queue`: Returns live queue details for a specific appointment owned by the customer (`403 Forbidden` for other customers).
- **Privacy Guarantee**: DTO (`CustomerQueueStatusResponse`) never returns other customers' `customerId`, names, emails, or appointment purposes.
- **Polling**: `CustomerLiveQueuePage.jsx` supports manual **Refresh** and toggleable 12-second auto-refresh polling.

---

## 7. Estimated Waiting Time (EWT) Calculation

- **Implementation**: `QueueToken` (`calledAt`, `servingStartedAt`, `completedAt`), `StaffQueueService`, `CustomerQueueService`, `CustomerQueueStatusResponse`, `CustomerLiveQueuePage.jsx`.
- **Lifecycle Timestamp Recording**:
  - `calledAt`: recorded when `callNextToken` transitions token to `CALLED`.
  - `servingStartedAt`: recorded when `updateTokenStatus` transitions token to `SERVING`.
  - `completedAt`: recorded on completion (`COMPLETED`). Never overwritten by `CANCELLED`.
- **Average Service Duration Resolution**:
  - Queries up to 50 recent `COMPLETED` (non-`CANCELLED`) tokens for the service with valid non-null timestamps (`completedAt >= servingStartedAt`).
  - If at least `app.ewt.min-historical-samples` (default `3`) valid samples exist, computes the mean duration in minutes (`max(1, round(avgSeconds / 60))`).
  - Otherwise falls back cleanly to `ServiceOffering.durationMinutes` (or `app.ewt.default-service-duration-minutes` = `15` if unavailable).
- **Single-Counter Formula for `CONFIRMED` + `WAITING` Tokens**:
  - When counter is `SERVING`:
    `remainingCurrent = max(avgDuration - elapsedServingMinutes, 0)` *(if `servingStartedAt` is missing or in the future, uses `avgDuration`)*
    `EWT = remainingCurrent + (confirmedWaitingAhead * avgDuration)`
  - When counter is `CALLED`:
    `EWT = avgDuration + (confirmedWaitingAhead * avgDuration)`
  - When counter is `IDLE`:
    `EWT = confirmedWaitingAhead * avgDuration`
- **Edge Cases**:
  - Clamped so `estimatedWaitingMinutes` is never negative.
  - `BOOKED` appointments return `estimationAvailable = false` and `"Awaiting staff confirmation"` (avoiding misleading numbers before confirmation).
  - Customer's own `CALLED` / `SERVING` token returns `0` minutes (`"Proceed to counter"` / `"Currently being served"`).
  - `COMPLETED` and `CANCELLED` return `estimationAvailable = false` with explicit status messages.

---

## 8. Customer Notifications

- **Implementation**: `NotificationService`, `NotificationController`, `CustomerNotification`, `CustomerNotificationRepository`, `CustomerNotificationsPage.jsx`, `Navbar.jsx`.
- Automatically persisted within the same database transaction as lifecycle state changes:
  - `TOKEN_CALLED` (when token becomes `CALLED`)
  - `TOKEN_SERVING` (when token starts `SERVING`)
  - `APPOINTMENT_COMPLETED` (when completed via queue or staff appointment desk)
  - `APPOINTMENT_CANCELLED` (when cancelled by customer, staff, or admin)
- **Deduplication**: Enforced via unique constraint `uk_notifications_appointment_type` on `(appointment_id, type)` plus pre-insert checks and `DataIntegrityViolationException` safety.
- **Customer Controls**: View all or unread-only notifications, see Navbar unread count badge, mark individual notifications read (`PATCH /api/notifications/{id}/read`), or mark all read (`PATCH /api/notifications/read-all`). Strict customer ownership (`403 Forbidden` if accessing another user's notification).

---

## 9. Admin Service, Appointment & Queue Monitoring

- **Service Management** (`ServiceCatalogController`, `AdminServicesPage.jsx`): Full CRUD listing (active + inactive), creation, updates, and status activation/deactivation with confirmation prompts.
- **Appointments Monitoring** (`AppointmentController`, `AdminAppointmentsPage.jsx`): Filter all system appointments by date, status, and service; inspect details; perform staff/admin status transitions.
- **Read-Only Live Queue Monitoring** (`AdminQueueController`, `AdminQueueService`, `AdminLiveQueuePage.jsx`): Read-only transactional summary returning `totalWaiting`, `totalCalled`, `totalServing`, `totalCompleted`, `totalCancelled`, per-service breakdown cards, and privacy-safe `AdminQueueTokenResponse` rows (no customer PII, no mutating queue controls).

---

## 10. Admin Analytics & Reports

- **Implementation**: `AdminAnalyticsController`, `AdminAnalyticsService`, `AdminAnalyticsPage.jsx`.
- Endpoint: `GET /api/admin/analytics/reports?startDate=&endDate=&serviceId=` (`ADMIN` only, read-only transaction).
- Validates date ranges (`startDate <= endDate`) and `serviceId` existence (`404` if unknown service).
- Uses database `GROUP BY` aggregation queries in `AppointmentRepository` and `QueueTokenRepository` to compute:
  - Appointment summary (`totalAppointments`, `bookedAppointments`, `confirmedAppointments`, `completedAppointments`, `cancelledAppointments`, `totalTokens`)
  - Token status breakdown (`waitingTokens`, `calledTokens`, `servingTokens`, `completedTokens`, `cancelledTokens`)
  - Per-service performance (`totalAppointments`, `completedAppointments`, `cancelledAppointments`, `totalTokens`)
  - Daily trend counts (`date`, `totalAppointments`, `completedAppointments`, `cancelledAppointments`, `totalTokens`)
- Visualized with responsive KPI cards, summary bars/charts, and filter controls in `AdminAnalyticsPage.jsx`.
