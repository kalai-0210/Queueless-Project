# QueueLess – Smart Appointment & Token Management System

**QueueLess** is a full-stack microservices application for booking service appointments, managing customer queues with sequential tokens, enforcing single-counter queue discipline, providing real-time estimated waiting times, delivering persistent in-app notifications, and monitoring service operations.

Built with **Java 21**, **Spring Boot 3.5**, **Spring Cloud 2025.0**, **Netflix Eureka**, **Spring Cloud Gateway**, **Spring Security (Stateless JWT + HttpOnly Cookie)**, **MySQL 8**, and **React 18 + Vite 6**.

---

## Problem Statement

Traditional service centers (clinics, bank branches, help desks, and public counters) often struggle with uncoordinated walk-in crowds, unclear wait times, manual paper tokens, and customers arriving without knowing whether their booking is ready or how many people remain ahead of them. At the same time, staff counters can accidentally call multiple customers at once without strict synchronization, and administrators lack real-time visibility into queue bottlenecks.

## Project Objectives

- Separate authentication, service discovery, routing, and appointment/queue workflows into isolated, maintainable microservices.
- Give **Customers** a self-service portal to browse services, book appointments, automatically receive sequential tokens, track live queue progress with estimated wait times, receive status notifications, and cancel eligible bookings.
- Give **Staff** a dedicated counter desk to confirm booked appointments before calling tokens, advance tokens safely under single-counter concurrency protection, and complete or cancel active visits.
- Give **Admins** full control over the service catalog, user visibility, appointment monitoring, read-only live queue oversight, and historical queue analytics/reports.

---

## Main Features

### Customer Portal (`CUSTOMER`)
- **Registration & Sign-In**: Account creation with BCrypt password hashing and stateless JWT authentication (`HttpOnly` cookie for browsers + `Bearer` token support for API clients).
- **Service Browsing & Appointment Booking**: Browse active services, select future dates/times, and receive a unique appointment reference (`QL-YYYYMMDD-XXXXXX`) plus an automatically generated daily per-service queue token (`001`, `002`, ...).
- **My Appointments & Cancellation**: Filter bookings (`ALL`, `BOOKED`, `CONFIRMED`, `CANCELLED`, `COMPLETED`), inspect details, and cancel eligible bookings (completed appointments/tokens are protected against cancellation).
- **Live Queue Tracker & Estimated Waiting Time (EWT)**: Real-time view of active token status, confirmed customers ahead, counter state (`Idle` / `Token Called` / `Serving`), and estimated waiting time computed from historical completion pace or configured service duration (auto-refreshes every 12 seconds).
- **In-App Notifications**: Persistent notifications for `TOKEN_CALLED`, `TOKEN_SERVING`, `APPOINTMENT_COMPLETED`, and `APPOINTMENT_CANCELLED` with unread badge counts and mark-as-read support.

### Staff Counter Portal (`STAFF`)
- **Staff Appointments Desk**: Filter appointments by date, status (including one-click **Awaiting Confirmation**), and service; review and confirm `BOOKED` appointments (`CONFIRMED`) or mark/cancel eligible visits.
- **Staff Live Queue Management**: Separate operational queues (`Currently Serving`, `Called Tokens`, `Confirmed Waiting Queue`, `Awaiting Confirmation (Booked)`, `Completed Tokens`, `Cancelled Tokens`).
- **Mandatory Confirmation Gate & Single-Counter Protection**: Only `CONFIRMED` appointments can be summoned via **Call Next Token**, and database-locked coordination ensures at most one active (`CALLED` or `SERVING`) token per service per date at any moment.

### Admin Control Center (`ADMIN`)
- **Service Management**: View active and inactive services, create new services, edit names/descriptions/durations, and toggle active status.
- **Appointments Monitoring**: Cross-service appointment table with date, status, and service filters plus status transition controls.
- **Read-Only Live Queue Monitoring**: Aggregate KPI cards (`Waiting`, `Called`, `Serving`, `Completed`, `Cancelled`), per-service queue breakdowns, currently serving tokens, and privacy-safe token tables (auto-refreshes every 12 seconds).
- **Analytics & Reports**: Date-range and service-filtered summaries, appointment/token status breakdowns, service-wise performance charts, and daily volume statistics.

---

## Technologies Used

| Layer | Technology |
| --- | --- |
| Language & Build | **Java 21**, **Maven 3.9+** |
| Backend Frameworks | **Spring Boot `3.5.16`**, **Spring Cloud `2025.0.3`** |
| Service Discovery & Gateway | **Netflix Eureka** (`eureka-server`, Discovery Client), **Spring Cloud Gateway Server WebFlux** |
| Security & Auth | **Spring Security**, **JJWT `0.12.6`**, **BCryptPasswordEncoder**, `HttpOnly` cookie + `Bearer` JWT |
| Persistence | **Spring Data JPA / Hibernate**, **MySQL 8.0** (runtime), **H2** (in-memory test profile) |
| Frontend | **React 18**, **Vite 6**, **React Router 7**, **Axios**, **Lucide React** |
| Testing | **JUnit 5**, **Spring Boot Test / MockMvc / WebTestClient**, **Mockito**, **Vite Production Build** |

---

## User Roles

| Role | Access Scope |
| --- | --- |
| `CUSTOMER` | Register/login, view active services, book & cancel own appointments, view own live queue & EWT, read own notifications |
| `STAFF` | View staff appointment schedule, confirm/complete/cancel appointments, operate Staff Live Queue (`Call Next`, `Start Serving`, `Mark Completed`, `Cancel`) |
| `ADMIN` | Manage service catalog, list registered users, monitor all appointments, monitor read-only live queues, view analytics reports |

---

## Project Architecture

```mermaid
flowchart LR
    React["React + Vite (5173)"] -->|"Axios (withCredentials: true)"| GW["API Gateway (8080)"]
    Client["Postman / API Client"] -->|"Authorization: Bearer JWT"| GW

    GW -->|"lb://auth-user-service<br/>/api/auth/**, /api/users/**"| Auth["Auth & User Service (8081)"]
    GW -->|"lb://appointment-service<br/>/api/services/**, /api/appointments/**,<br/>/api/staff/**, /api/admin/**, /api/notifications/**"| Appt["Appointment Service (8082)"]

    Auth -->|"Spring Data JPA"| AuthDB[("MySQL: queueless_auth_db")]
    Appt -->|"Spring Data JPA"| ApptDB[("MySQL: queueless_appointment_db")]

    GW -.->|"Discovery Client"| Eureka["Eureka Server (8761)"]
    Auth -.->|"Registers Instance"| Eureka
    Appt -.->|"Registers Instance"| Eureka
```

Further reading:
- [Phase 1 Architecture (Foundation & Auth)](docs/architecture/phase-1-architecture.md)
- [Phase 2 Architecture (Appointment Management)](docs/architecture/phase-2-appointment-architecture.md)
- [Phase 3 Complete Architecture (Queue, EWT & Notifications)](docs/architecture/phase-3-queue-architecture.md)
- [Feature Documentation](docs/features/feature-guide.md)
- [REST API Reference](docs/api/api-reference.md)
- [Testing & Regression Report](docs/testing/testing-report.md)
- [Flyway Database Migration & Deployment Guide](docs/deployment/flyway-database-migrations.md)

---

## Folder Structure

```text
QueueLess/
├── backend/
│   ├── eureka-server/                  # Port 8761 – Netflix Eureka Service Registry
│   ├── api-gateway/                    # Port 8080 – Spring Cloud Gateway (WebFlux + CORS + Discovery)
│   ├── auth-user-service/              # Port 8081 – Registration, Login, JWT, Users (queueless_auth_db)
│   └── appointment-service/            # Port 8082 – Services, Appointments, Tokens, Queue, EWT, Notifications, Analytics
├── frontend/                           # Port 5173 – React + Vite UI
│   ├── src/
│   │   ├── api/                        # httpClient.js, authApi.js, appointmentApi.js
│   │   ├── components/                 # Navbar, ProtectedRoute, AlertBanner, ConfirmDialog, FormField, StatusBadge, TokenBadge
│   │   ├── context/                    # AuthContext (session state + role-based redirects)
│   │   ├── pages/                      # Login, Register, Dashboard, Services, BookAppointment, MyAppointments,
│   │   │                               # AppointmentDetails, CustomerLiveQueue, CustomerNotifications,
│   │   │                               # StaffAppointments, StaffLiveQueue, AdminServices, AdminAppointments,
│   │   │                               # AdminLiveQueue, AdminAnalytics
│   │   └── utils/                      # formatters.js, validation.js
│   ├── .env.example
│   ├── package.json
│   └── vite.config.js
├── docs/
│   ├── api/
│   │   └── api-reference.md
│   ├── architecture/
│   │   ├── phase-1-architecture.md
│   │   ├── phase-2-appointment-architecture.md
│   │   └── phase-3-queue-architecture.md
│   ├── features/
│   │   └── feature-guide.md
│   ├── sql/
│   │   ├── init-auth-db.sql
│   │   └── init-appointment-db.sql
│   └── testing/
│       └── testing-report.md
└── README.md
```

---

## Backend Services and Ports

| Service | Application Name | Port | Database |
| --- | --- | --- | --- |
| Eureka Server | `eureka-server` | `8761` | None |
| API Gateway | `api-gateway` | `8080` | None |
| Auth & User Service | `auth-user-service` | `8081` | `queueless_auth_db` |
| Appointment Service | `appointment-service` | `8082` | `queueless_appointment_db` |
| React Frontend (Vite) | `queueless-frontend` | `5173` | None (Browser client) |
| MySQL Server | Local MySQL 8 | `3306` | `queueless_auth_db`, `queueless_appointment_db` |

---

## Database Configuration

Each backend domain service owns its own dedicated MySQL 8 schema:

1. Initialize the Auth schema using [docs/sql/init-auth-db.sql](docs/sql/init-auth-db.sql) (`queueless_auth_db`).
2. Initialize the Appointment schema using [docs/sql/init-appointment-db.sql](docs/sql/init-appointment-db.sql) (`queueless_appointment_db`).

Schema tables are versioned via **Flyway** (`V1__init_auth_schema.sql` and `V1__init_appointment_schema.sql`), with Hibernate `ddl-auto=validate` ready in `application-prod.yml`. See [docs/deployment/flyway-database-migrations.md](docs/deployment/flyway-database-migrations.md) for backup, existing-database baseline, and fresh-database instructions:
- **`queueless_auth_db`**: `users`
- **`queueless_appointment_db`**: `services`, `appointments`, `queue_tokens`, `queue_counters`, `customer_notifications`

> **Database Isolation Rule:** `appointment-service` never queries `queueless_auth_db` directly; it identifies users solely from verified JWT claims.

---

## Installation & Environment Setup

### Prerequisites
- **Java 21 JDK** (`java -version`)
- **Maven 3.9+** (`mvn -version`)
- **Node.js 20+ & npm** (`node -v`, `npm -v`)
- **MySQL 8.0** running locally on port `3306`

### Environment Configuration
No database passwords or signing keys are stored in tracked source files. Copy each template file into a git-ignored `.env` file before starting the backend and frontend:

- Auth Service: copy [backend/auth-user-service/.env.example](backend/auth-user-service/.env.example) to `backend/auth-user-service/.env`
- Appointment Service: copy [backend/appointment-service/.env.example](backend/appointment-service/.env.example) to `backend/appointment-service/.env`
- Frontend: copy [frontend/.env.example](frontend/.env.example) to `frontend/.env`

Ensure both `auth-user-service` and `appointment-service` share the **same** signing key setting (minimum 32 characters) and cookie name (`queueless_token`) so `appointment-service` can validate tokens issued by `auth-user-service`.

---

## How to Run the Complete Application

Start services in the following order in separate terminals:

1. **Eureka Server (`8761`)**
   ```powershell
   cd backend/eureka-server
   mvn spring-boot:run
   ```
2. **Auth & User Service (`8081`)**
   ```powershell
   cd backend/auth-user-service
   mvn spring-boot:run
   ```
3. **Appointment Service (`8082`)**
   ```powershell
   cd backend/appointment-service
   mvn spring-boot:run
   ```
4. **API Gateway (`8080`)**
   ```powershell
   cd backend/api-gateway
   mvn spring-boot:run
   ```
   Confirm `API-GATEWAY`, `AUTH-USER-SERVICE`, and `APPOINTMENT-SERVICE` appear as `UP` in the Eureka dashboard (`http://localhost:8761`).
5. **React Frontend (`5173`)**
   ```powershell
   cd frontend
   npm install
   npm run dev
   ```
   Open `http://localhost:5173`.

### Creating Local `STAFF` / `ADMIN` Accounts Safely
Public registration always assigns the `CUSTOMER` role. To set up local test `STAFF` or `ADMIN` accounts:
1. Register an account through `/register` or `POST /api/auth/register`.
2. Update the user's `role` in `queueless_auth_db.users` (`'STAFF'` or `'ADMIN'`), then log in again so the newly issued JWT carries the updated role claim.

---

## Testing Instructions

Automated backend tests run against an isolated in-memory H2 database (`MODE=MySQL`), so no live MySQL server is required to run the test suite:

```powershell
# Run each backend module test & package suite independently
mvn -f backend/eureka-server/pom.xml clean test package
mvn -f backend/auth-user-service/pom.xml clean test package
mvn -f backend/appointment-service/pom.xml clean test package
mvn -f backend/api-gateway/pom.xml clean test package

# Build frontend production bundle
cd frontend
npm run build
```

Latest verified regression totals: **67/67 backend tests passing** and **frontend production build passing**. See [docs/testing/testing-report.md](docs/testing/testing-report.md) for the full per-module breakdown and manual end-to-end verification checklist.
