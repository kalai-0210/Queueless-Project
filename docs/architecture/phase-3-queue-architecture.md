# QueueLess – Phase 3 Architecture: Queue Tokens, EWT & Notifications

## 1. System Overview

QueueLess follows a microservice architecture composed of one **Service Registry**, one **Edge API Gateway**, two **Independent Business Microservices**, two **Isolated MySQL Schemas**, and a single-page **React + Vite Frontend**.

```mermaid
flowchart TB
    UI["React + Vite Frontend (5173)<br/>HttpOnly Cookie Session (withCredentials)"] -->|"All API calls -> :8080"| GW["API Gateway (8080)<br/>WebFlux + CORS + Discovery Locator"]
    API["Postman / External Client<br/>Authorization: Bearer JWT"] --> GW

    GW -->|"lb://auth-user-service<br/>/api/auth/**, /api/users/**"| Auth["Auth & User Service (8081)"]
    GW -->|"lb://appointment-service<br/>/api/services/**, /api/appointments/**,<br/>/api/staff/**, /api/admin/**, /api/notifications/**"| Appt["Appointment Service (8082)"]

    Auth -->|"JPA"| AuthDB[("queueless_auth_db<br/>users")]
    Appt -->|"JPA"| ApptDB[("queueless_appointment_db<br/>services, appointments,<br/>queue_tokens, queue_counters,<br/>customer_notifications")]

    GW -.->|"Fetch Registry"| Eureka["Eureka Server (8761)"]
    Auth -.->|"Heartbeat & Metadata"| Eureka
    Appt -.->|"Heartbeat & Metadata"| Eureka
```

---

## 2. Microservice Responsibilities

### Eureka Server (`eureka-server`, Port `8761`)
- Standalone Netflix Eureka Server (`@EnableEurekaServer`) with `register-with-eureka: false` and `fetch-registry: false`.
- Maintains a live registry of `API-GATEWAY`, `AUTH-USER-SERVICE`, and `APPOINTMENT-SERVICE`.

### API Gateway (`api-gateway`, Port `8080`)
- Spring Cloud Gateway Server WebFlux (`spring-cloud-starter-gateway-server-webflux`).
- Resolves backend instances dynamically using Eureka (`lb://auth-user-service`, `lb://appointment-service`) and Spring Cloud LoadBalancer without hardcoding backend host/port targets in the frontend.
- Configured routes in `api-gateway/src/main/resources/application.yml`:
  - `/api/auth/**` -> `lb://auth-user-service`
  - `/api/users/**` -> `lb://auth-user-service`
  - `/api/services/**` -> `lb://appointment-service`
  - `/api/appointments/**` -> `lb://appointment-service`
  - `/api/staff/**` -> `lb://appointment-service`
  - `/api/admin/**` -> `lb://appointment-service`
  - `/api/notifications/**` -> `lb://appointment-service`
- Centralizes CORS for `http://localhost:5173` (`allowCredentials: true`, `GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `OPTIONS`) and applies `DedupeResponseHeader` to avoid duplicate CORS headers.
- Formats gateway-level errors (`404` unknown route, `503` downstream unavailable) cleanly via `GatewayErrorHandler` and logs request latency via `RequestLoggingFilter`.

### Auth & User Service (`auth-user-service`, Port `8081`)
- Owns `queueless_auth_db` (`users` table).
- Handles user registration (default `CUSTOMER` role, email uniqueness check, `BCryptPasswordEncoder`), login verification, JWT signing, `HttpOnly` cookie creation/clearing, and profile retrieval/updates.

### Appointment Service (`appointment-service`, Port `8082`)
- Owns `queueless_appointment_db` (`services`, `appointments`, `queue_tokens`, `queue_counters`, `customer_notifications`).
- Handles service catalog management, appointment booking/cancellation, sequential token generation, mandatory staff appointment confirmation, single-counter queue operations, customer live queue & Estimated Waiting Time (EWT), persistent notifications, read-only admin queue monitoring, and historical analytics reports.
- Never reads or writes `queueless_auth_db`. Users are linked logically by the verified `userId` (`customerId`) from the JWT.

---

## 3. Inter-Service Communication, JWT & Role-Based Authorization

### Stateless Authentication Flow
1. User authenticates against `auth-user-service` via API Gateway (`POST /api/auth/login`).
2. `auth-user-service` signs an HS256 JWT (JJWT `0.12.6`) containing claims: `sub` (email), `userId`, `email`, and `role` (`CUSTOMER`, `STAFF`, `ADMIN`).
3. Login responds with:
   - An `HttpOnly`, `SameSite=Lax` cookie (`queueless_token`) consumed automatically by Axios (`withCredentials: true`) in React.
   - A JSON body (`token`, `tokenType`, `expiresIn`, `user`) usable by API clients via `Authorization: Bearer <token>`.
4. Gateway passes `Cookie` and `Authorization` headers untouched to downstream microservices.
5. `appointment-service` validates JWT signatures and expiration locally using its own `JwtAuthenticationFilter` (`SecurityConfig` + `@PreAuthorize`), avoiding network round-trips to `auth-user-service` on every request.

### Authorization Matrix
- **Public**: `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/logout`, `GET /api/services`, `GET /api/services/{id}`, `/actuator/health`, `/actuator/info`.
- **`CUSTOMER`**: `POST /api/appointments`, `GET /api/appointments/my`, `GET /api/appointments/my/queue`, `GET /api/appointments/{id}/queue`, `/api/notifications/**`, plus owner-checked `GET /api/appointments/{id}` and `PATCH /api/appointments/{id}/cancel`.
- **`STAFF`**: `/api/staff/queue/**` (`STAFF` only), plus `/api/staff/appointments/**`, `GET /api/appointments/{id}`, and `PATCH /api/appointments/{id}/cancel`.
- **`ADMIN`**: `GET /api/users`, `POST/PUT/PATCH /api/services/**`, `/api/admin/**` (services, appointments, read-only queue summary/tokens, analytics reports), `/api/staff/appointments/**`, `GET /api/appointments/{id}`, and `PATCH /api/appointments/{id}/cancel`.

---

## 4. Database Design (`queueless_appointment_db`)

| Table | Entity | Purpose & Key Constraints |
| --- | --- | --- |
| `services` | `ServiceOffering` | Bookable services (`name` unique, `description`, `duration_minutes`, `is_active`). Seeded with 4 defaults if empty when enabled. |
| `appointments` | `Appointment` | Bookings (`appointment_reference` unique, `customer_id`, `service_id`, `appointment_date`, `preferred_time`, `status`, `purpose`). |
| `queue_tokens` | `QueueToken` | Sequential daily tokens per service (`appointment_id` unique, `(service_id, appointment_date, sequence_number)` unique, `(service_id, appointment_date, token_number)` unique, `called_at`, `serving_started_at`, `completed_at`). |
| `queue_counters` | `QueueCounter` | Single-counter coordination row per `(service_id, appointment_date)` (`uk_queue_counters_service_date`) locked via `PESSIMISTIC_WRITE`. |
| `customer_notifications` | `CustomerNotification` | Persistent customer notifications (`(appointment_id, type)` unique constraint preventing duplicates). |

---

## 5. Role Workflows

### Combined Lifecycle State Diagram

```mermaid
stateDiagram-v2
    [*] --> Booked_Waiting : Customer books appointment (Token generated)
    Booked_Waiting --> Confirmed_Waiting : Staff/Admin confirms appointment
    Booked_Waiting --> Cancelled : Owner or Staff/Admin cancels
    Confirmed_Waiting --> Cancelled : Owner or Staff/Admin cancels

    Confirmed_Waiting --> Confirmed_Called : Staff calls next token (single counter free)
    Confirmed_Called --> Confirmed_Serving : Staff starts serving
    Confirmed_Called --> Cancelled : Staff/Customer cancels eligible appointment
    Confirmed_Serving --> Completed : Staff marks token completed (Appointment + Token = COMPLETED)
    Confirmed_Serving --> Cancelled : Staff/Customer cancels active appointment
```

### Customer Workflow
1. Log in -> browse active services (`/services`) -> book appointment (`/appointments/book`) -> automatically receive token `#001`, `#002`, etc.
2. Track booking status (`BOOKED` -> `CONFIRMED` -> `COMPLETED` / `CANCELLED`) on `/appointments` and `/appointments/:id`.
3. Follow live queue position, counter state (`Idle`, `Token Called`, `Serving`), and Estimated Waiting Time on `/queue` (12s auto-refresh).
4. Review status notifications (`TOKEN_CALLED`, `TOKEN_SERVING`, `APPOINTMENT_COMPLETED`, `APPOINTMENT_CANCELLED`) on `/notifications` and in the Navbar unread badge.

### Staff Workflow
1. Open `/staff/appointments` (click **Awaiting Confirmation** or filter by date/service) -> review `BOOKED` appointments -> click **Confirm**.
2. Open `/staff/queue`, select service & date -> see **Confirmed Waiting Queue** separated from **Awaiting Confirmation (Booked)**.
3. Click **Call Next Token** -> next confirmed token moves to **Called Tokens** (counter becomes busy until completed or cancelled).
4. Click **Start Serving** (`CALLED -> SERVING`, records `servingStartedAt`) -> click **Mark Completed** (`SERVING -> COMPLETED`, records `completedAt` and syncs appointment status to `COMPLETED`).

### Admin Workflow
1. Manage service catalog and active/inactive availability at `/admin/services`.
2. Monitor or cancel/update customer appointments across all services at `/admin/appointments`.
3. Inspect read-only live queue KPIs (`Waiting`, `Called`, `Serving`, `Completed`, `Cancelled`) and token status tables at `/admin/queue`.
4. Generate historical date-range and service-filtered operational reports at `/admin/analytics`.
