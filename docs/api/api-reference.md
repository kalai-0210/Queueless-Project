# QueueLess – REST API Reference

All client requests must go through **API Gateway**:

```text
Base URL: http://localhost:8080
```

## Authentication & Error Conventions

- **Browser Clients**: Authenticate via `POST /api/auth/login`; the backend sets an `HttpOnly`, `SameSite=Lax` cookie (`queueless_token`) sent automatically by Axios (`withCredentials: true`).
- **API / Postman Clients**: Read the `token` field from `POST /api/auth/login` and pass:
  `Authorization: Bearer <jwt-token>`
- **Standard Error JSON (`ApiErrorResponse`)**:
  - `400 Bad Request`: Validation errors or invalid state transition (e.g., past date, unconfirmed/non-eligible queue action, cancelling completed appointment).
  - `401 Unauthorized`: Missing, malformed, or expired JWT.
  - `403 Forbidden`: Authenticated user lacks the required role or does not own the resource.
  - `404 Not Found`: Missing resource (`serviceId`, `appointmentId`, `tokenId`, notification ID, or unknown route).
  - `409 Conflict`: Duplicate unique resource (email/service name) or single-counter conflict (`CALLED` / `SERVING` token already active for that service and date).

---

## 1. Auth & User Service Routes (`lb://auth-user-service`)

| Method | Path | Required Role | Description |
| --- | --- | --- | --- |
| `POST` | `/api/auth/register` | Public | Register a new `CUSTOMER` (`name`, `email`, `password`, `phone`). Self-requested non-customer roles are ignored. |
| `POST` | `/api/auth/login` | Public | Validate `email` + `password`; returns JWT + user summary and sets `queueless_token` `HttpOnly` cookie. |
| `POST` | `/api/auth/logout` | Public | Clears the `queueless_token` cookie. |
| `GET` | `/api/users/me` | Authenticated (`CUSTOMER`, `STAFF`, `ADMIN`) | Return the currently authenticated user's profile (`id`, `name`, `email`, `phone`, `role`, `createdAt`). |
| `PUT` | `/api/users/me` | Authenticated (`CUSTOMER`, `STAFF`, `ADMIN`) | Update current user's `name` and `phone`. |
| `GET` | `/api/users` | `ADMIN` | List all registered users (passwords are never returned). |

---

## 2. Service Catalog Routes (`lb://appointment-service`)

| Method | Path | Required Role | Description |
| --- | --- | --- | --- |
| `GET` | `/api/services` | Public | List all currently active services. |
| `GET` | `/api/services/{id}` | Public | Get details for an active service (`404` / `400` if inactive or missing). |
| `POST` | `/api/services` | `ADMIN` | Create a new service (`name`, `description`, `durationMinutes`). Returns `201 Created`. |
| `PUT` | `/api/services/{id}` | `ADMIN` | Update service `name`, `description`, and `durationMinutes`. |
| `PATCH` | `/api/services/{id}/status` | `ADMIN` | Activate or deactivate a service (`{ "isActive": true/false }`). |
| `GET` | `/api/admin/services` | `ADMIN` | List all services including inactive ones. |

---

## 3. Appointment Routes (`lb://appointment-service`)

| Method | Path | Required Role | Description |
| --- | --- | --- | --- |
| `POST` | `/api/appointments` | `CUSTOMER` | Book an appointment (`serviceId`, `appointmentDate`, `preferredTime`, `purpose`). Automatically generates a daily per-service queue token (`001`, ...). Returns `201 Created`. |
| `GET` | `/api/appointments/my` | `CUSTOMER` | List authenticated customer's appointments, optionally filtered by `?status=BOOKED\|CONFIRMED\|CANCELLED\|COMPLETED`. |
| `GET` | `/api/appointments/{id}` | Owner `CUSTOMER`, `STAFF`, or `ADMIN` | Retrieve appointment details with token information. |
| `PATCH` | `/api/appointments/{id}/cancel` | Owner `CUSTOMER`, `STAFF`, or `ADMIN` | Cancel an active (`BOOKED` or `CONFIRMED`) appointment and its non-completed token. Rejects `COMPLETED` or already `CANCELLED` appointments (`400`). |
| `GET` | `/api/staff/appointments` | `STAFF` or `ADMIN` | List appointments filtered optionally by `?date=YYYY-MM-DD`, `?status=`, `?serviceId=`. |
| `PATCH` | `/api/staff/appointments/{id}/status` | `STAFF` or `ADMIN` | Update appointment status (`CONFIRMED`, `COMPLETED`, or `CANCELLED` in body `{ "status": "..." }`). Enforces valid transitions. |
| `GET` | `/api/admin/appointments` | `ADMIN` | List all appointments across services, optionally filtered by `?date=YYYY-MM-DD`, `?status=`, `?serviceId=`. |

---

## 4. Customer Live Queue & Estimated Waiting Time Routes (`lb://appointment-service`)

| Method | Path | Required Role | Description |
| --- | --- | --- | --- |
| `GET` | `/api/appointments/my/queue` | `CUSTOMER` | List active (`WAITING`, `CALLED`, `SERVING`) queue tokens for the authenticated customer, including queue position, counter status (`IDLE`, `CALLED`, `SERVING`), and EWT fields. |
| `GET` | `/api/appointments/{appointmentId}/queue` | Owner `CUSTOMER` | Retrieve live queue status and EWT for a specific owned appointment (`403` if owned by another customer). |

**`CustomerQueueStatusResponse` Fields:**
`appointmentId`, `appointmentReference`, `serviceId`, `serviceName`, `serviceDurationMinutes`, `appointmentDate`, `preferredTime`, `appointmentStatus`, `tokenId`, `tokenNumber`, `tokenStatus`, `waitingTokensAhead`, `totalWaitingTokens`, `currentlyServingTokenNumber`, `checkedAt`, `estimatedWaitingMinutes`, `estimatedWaitingText`, `averageServiceDurationMinutes`, `confirmedWaitingAhead`, `currentCounterStatus`, `estimationAvailable`, `estimationMessage`.

---

## 5. Staff Live Queue Routes (`lb://appointment-service`)

| Method | Path | Required Role | Description |
| --- | --- | --- | --- |
| `GET` | `/api/staff/queue` | `STAFF` | Get full counter overview for `?serviceId={id}&date=YYYY-MM-DD` (`currentServing`, `waiting` [`CONFIRMED`+`WAITING`], `pendingConfirmation` [`BOOKED`+`WAITING`], `called`, `serving`, `completed`, `cancelled`, `allTokens`). |
| `GET` | `/api/staff/queue/serving` | `STAFF` | List all tokens currently in `SERVING` status for `?date=YYYY-MM-DD` (defaults to today). |
| `POST` | `/api/staff/queue/call-next` | `STAFF` | Acquire `(serviceId, date)` `QueueCounter` write lock and call the next eligible `CONFIRMED` + `WAITING` token (`CALLED`). Returns `409 Conflict` if a `CALLED`/`SERVING` token is active, or `400 Bad Request` if no confirmed waiting tokens exist. |
| `PATCH` | `/api/staff/queue/tokens/{tokenId}/status` | `STAFF` | Transition an active token (`CALLED -> SERVING`, `SERVING -> COMPLETED`, or `-> CANCELLED` in `{ "status": "..." }`). Direct `WAITING -> CALLED/SERVING/COMPLETED` transitions are rejected (`400`). |

---

## 6. Customer Notification Routes (`lb://appointment-service`)

| Method | Path | Required Role | Description |
| --- | --- | --- | --- |
| `GET` | `/api/notifications/my` | `CUSTOMER` | List customer's notifications sorted newest first. Supports `?unreadOnly=true\|false`. |
| `GET` | `/api/notifications/unread-count` | `CUSTOMER` | Return `{ "unreadCount": <count> }` for the authenticated customer. |
| `PATCH` | `/api/notifications/{id}/read` | Owner `CUSTOMER` | Mark a notification as read (`403` if owned by another customer). |
| `PATCH` | `/api/notifications/read-all` | `CUSTOMER` | Mark all unread notifications for the authenticated customer as read. |

---

## 7. Admin Monitoring & Analytics Routes (`lb://appointment-service`)

| Method | Path | Required Role | Description |
| --- | --- | --- | --- |
| `GET` | `/api/admin/queue/summary` | `ADMIN` | Read-only live queue totals (`Waiting`, `Called`, `Serving`, `Completed`, `Cancelled`) and per-service breakdown for `?date=YYYY-MM-DD` and optional `?serviceId=`. |
| `GET` | `/api/admin/queue/tokens` | `ADMIN` | Privacy-safe read-only token list for `?date=YYYY-MM-DD` and optional `?serviceId=` (omits customer IDs, emails, and purposes). |
| `GET` | `/api/admin/analytics/reports` | `ADMIN` | Historical aggregated report for `?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD` (defaults to last 7 days) and optional `?serviceId=`. Returns `summary`, `tokenStats`, `serviceStats`, and `dailyStats`. |

---

## 8. Sample API Payloads

### Login (`POST /api/auth/login`)
```json
{
  "email": "customer@example.com",
  "password": "<user-password>"
}
```

### Book Appointment (`POST /api/appointments`)
```json
{
  "serviceId": 1,
  "appointmentDate": "2026-12-25",
  "preferredTime": "10:30",
  "purpose": "Routine consultation"
}
```

### Call Next Token (`POST /api/staff/queue/call-next`)
```json
{
  "serviceId": 1,
  "date": "2026-12-25"
}
```

### Update Token Status (`PATCH /api/staff/queue/tokens/{tokenId}/status`)
```json
{
  "status": "SERVING"
}
```
