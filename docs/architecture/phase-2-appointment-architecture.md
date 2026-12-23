# QueueLess – Phase 2 Architecture: Appointment Management & Integration

## Overview

Phase 2 extends **QueueLess** with an independent **Appointment Management Microservice (`appointment-service`)**, load-balanced **API Gateway** routing via **Netflix Eureka**, a **Customer Appointment UI**, and an **Admin Service Management UI**, while keeping all Phase 1 authentication and user data strictly isolated in `auth-user-service`.

```mermaid
flowchart LR
    Browser["React + Vite (5173)"] -->|"Axios (withCredentials: true)"| GW["API Gateway (8080)"]
    Postman["Postman / API Client"] -->|"Authorization: Bearer JWT"| GW

    GW -->|"lb://auth-user-service<br/>/api/auth/**, /api/users/**"| Auth["Auth & User Service (8081)"]
    GW -->|"lb://appointment-service<br/>/api/services/**, /api/appointments/**, /api/admin/**"| Appt["Appointment Service (8082)"]

    Auth -->|"Spring Data JPA"| AuthDB[("MySQL: queueless_auth_db")]
    Appt -->|"Spring Data JPA"| ApptDB[("MySQL: queueless_appointment_db")]

    GW -.->|"Discovery Client"| Eureka["Eureka Server (8761)"]
    Auth -.->|"Registers Instance"| Eureka
    Appt -.->|"Registers Instance"| Eureka
```

---

## Microservice Responsibilities & Ports

| Service | Application Name | Port | Database | Responsibility |
| --- | --- | --- | --- | --- |
| Eureka Server | `eureka-server` | `8761` | None | Central service registry |
| API Gateway | `api-gateway` | `8080` | None | Single entry point, discovery routing, CORS, error formatting |
| Auth & User Service | `auth-user-service` | `8081` | `queueless_auth_db` | Registration, login, BCrypt hashing, JWT signing, user profiles |
| Appointment Service | `appointment-service` | `8082` | `queueless_appointment_db` | Service catalog, appointment booking, history, cancellation, admin queries |
| React Frontend | `queueless-frontend` | `5173` | None | Login, Register, Customer Appointment UI, Admin Service UI |

> **Database Isolation Rule:** `appointment-service` never queries `queueless_auth_db` directly. It identifies customers solely through the verified `userId` and `role` claims inside the JWT.

---

## API Gateway Routing & Eureka Discovery

API Gateway (`spring-cloud-starter-gateway-server-webflux`) discovers downstream instances from Eureka (`http://localhost:8761/eureka/`) and forwards `Authorization` headers and `HttpOnly` cookies unchanged:

- `/api/auth/**` -> `lb://auth-user-service`
- `/api/users/**` -> `lb://auth-user-service`
- `/api/services/**` -> `lb://appointment-service`
- `/api/appointments/**` -> `lb://appointment-service`
- `/api/admin/**` -> `lb://appointment-service`

CORS allows `http://localhost:5173` (`allowCredentials: true`) with `GET`, `POST`, `PUT`, `PATCH`, `DELETE`, and `OPTIONS`, and `DedupeResponseHeader` prevents duplicate CORS headers.

---

## JWT Authentication & Role Authorization

1. `auth-user-service` signs HS256 JWT tokens using `JWT_SECRET` containing:
   - `sub`: user email
   - `userId`: numeric user ID
   - `email`: user email
   - `role`: `CUSTOMER`, `STAFF`, or `ADMIN`
2. `auth-user-service` returns the JWT both in the JSON login body (`token`) and as an `HttpOnly`, `SameSite=Lax` cookie (`queueless_token`).
3. `appointment-service` shares the same `JWT_SECRET` and `JWT_COOKIE_NAME` (`queueless_token`) via environment variables to verify signatures and expiration locally in `JwtAuthenticationFilter` without calling `auth-user-service` on every request.
4. Access rules enforced by `appointment-service`:
   - `GET /api/services`, `GET /api/services/{id}`: Public (active services only).
   - `POST /api/services`, `PUT /api/services/{id}`, `PATCH /api/services/{id}/status`, `GET /api/admin/services`, `GET /api/admin/appointments`: `ADMIN` only.
   - `POST /api/appointments`, `GET /api/appointments/my`: `CUSTOMER` only (`customerId` always extracted from verified JWT, never from request body).
   - `GET /api/appointments/{id}`, `PATCH /api/appointments/{id}/cancel`: Owner `CUSTOMER` or `ADMIN`.

---

## Appointment Database Schema (`queueless_appointment_db`)

### 1. `services` Table (`ServiceOffering`)
- `id` (`BIGINT`, PK, auto-increment)
- `name` (`VARCHAR(120)`, `NOT NULL`, `UNIQUE`)
- `description` (`VARCHAR(500)`, `NOT NULL`)
- `duration_minutes` (`INT`, `NOT NULL`)
- `is_active` (`BOOLEAN`, `NOT NULL`, default `true`, indexed via `idx_services_active`)
- `created_at` (`DATETIME`, `NOT NULL`, immutable)
- `updated_at` (`DATETIME`, `NOT NULL`)

Starter services seeded automatically on first startup when empty (`SEED_DEFAULT_SERVICES=true`):
`Doctor Consultation`, `Bank Account Services`, `Customer Support`, `General Enquiry`.

### 2. `appointments` Table (`Appointment`)
- `id` (`BIGINT`, PK, auto-increment)
- `appointment_reference` (`VARCHAR(32)`, `NOT NULL`, `UNIQUE`, e.g., `QL-20261223-A7K2M9`)
- `customer_id` (`BIGINT`, `NOT NULL`, logical user ID from JWT)
- `service_id` (`BIGINT`, `NOT NULL`, FK -> `services.id`)
- `appointment_date` (`DATE`, `NOT NULL`)
- `preferred_time` (`TIME`, `NOT NULL`)
- `status` (`VARCHAR(20)`, `NOT NULL`: `BOOKED`, `CONFIRMED`, `CANCELLED`, `COMPLETED`)
- `purpose` (`VARCHAR(500)`, `NOT NULL`)
- `created_at` (`DATETIME`, `NOT NULL`, immutable)
- `updated_at` (`DATETIME`, `NOT NULL`)
- Indexes: `idx_appointments_customer_date`, `idx_appointments_date_status`, `idx_appointments_service`.

---

## Appointment Lifecycle & Statuses

```mermaid
stateDiagram-v2
    [*] --> BOOKED : Customer books active service
    BOOKED --> CONFIRMED : Staff/Admin confirmation (future phase)
    BOOKED --> CANCELLED : Customer (owner) or Admin cancels
    CONFIRMED --> CANCELLED : Customer (owner) or Admin cancels
    CONFIRMED --> COMPLETED : Service completed (future phase)
```

- Past dates (and past times on today's date) are rejected (`400 Bad Request`).
- Inactive or non-existent services cannot be booked (`400` / `404`).
- `COMPLETED` and already `CANCELLED` appointments cannot be cancelled (`400 Bad Request`).

---

## End-to-End Request Workflows

### Customer Booking Workflow
1. Customer logs in via `/login` -> receives `queueless_token` `HttpOnly` cookie.
2. Customer visits `/services` (`GET http://localhost:8080/api/services`) and clicks **Book Appointment**.
3. React opens `/appointments/book?serviceId={id}`, validates date/time/purpose, and sends `POST http://localhost:8080/api/appointments`.
4. Gateway routes to `lb://appointment-service`; `appointment-service` verifies JWT, extracts `customerId`, checks active service & schedule, generates `QL-YYYYMMDD-XXXXXX`, saves with `BOOKED`, and returns `201 Created`.
5. Customer views bookings at `/appointments` (`GET /api/appointments/my`), opens `/appointments/:id` (`GET /api/appointments/{id}`), or cancels via confirmation modal (`PATCH /api/appointments/{id}/cancel`).

### Admin Service Management Workflow
1. Admin logs in and opens `/admin/services` (protected by `ProtectedRoute allowedRoles={['ADMIN']}`).
2. React fetches all active and inactive services via `GET http://localhost:8080/api/admin/services`.
3. Admin creates (`POST /api/services`), updates (`PUT /api/services/{id}`), or confirms activating/deactivating (`PATCH /api/services/{id}/status`) services; React refreshes the table after every change.
