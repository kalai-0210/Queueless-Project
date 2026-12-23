# QueueLess — Phase 1 Architecture

## Overview

Phase 1 establishes the microservices foundation, service discovery, API gateway routing, stateless JWT authentication, database-per-service isolation, and React frontend foundation for **QueueLess**.

```mermaid
flowchart LR
    React["React + Vite (5173)"] -->|"Axios (withCredentials: true)"| GW["API Gateway (8080)"]
    Postman["Postman / API Client"] -->|"Authorization: Bearer JWT"| GW
    GW -->|"Discovery: lb://auth-user-service"| Auth["Auth & User Service (8081)"]
    Auth -->|"Spring Data JPA"| MySQL[("MySQL: queueless_auth_db (3306)")]
    GW -.->|"Registers & fetches registry"| Eureka["Eureka Server (8761)"]
    Auth -.->|"Registers instance"| Eureka
```

## Components

1. **Eureka Server (`eureka-server`, port `8761`)**
   - Acts as the central service registry using `@EnableEurekaServer`.
   - Configured with `register-with-eureka: false` and `fetch-registry: false` so it runs standalone.

2. **API Gateway (`api-gateway`, port `8080`)**
   - Built with Spring Cloud Gateway Server WebFlux (`spring-cloud-starter-gateway-server-webflux`).
   - Registers with Eureka and uses `lb://auth-user-service` load-balanced discovery routing for `/api/auth/**` and `/api/users/**`.
   - Centralizes CORS configuration for `http://localhost:5173` with `allowCredentials: true`.
   - Formats gateway-level errors (`404` unknown routes, `503` downstream unavailable) as structured JSON via `GatewayErrorHandler`.

3. **Auth & User Service (`auth-user-service`, port `8081`)**
   - Independent Spring Boot service following layered architecture: `controller`, `service`, `repository`, `entity`, `dto`, `config`, `security`, `exception`.
   - Owns `queueless_auth_db` exclusively (`users` table). Future microservices (`appointment-service`, `queue-service`, `notification-service`) will never query `queueless_auth_db` directly.
   - Hashes passwords with `BCryptPasswordEncoder` and signs stateless HS256 JWTs (`userId`, `email`, `role` claims) using `JWT_SECRET` from environment variables.

4. **Frontend (`frontend`, port `5173`)**
   - Built with React, Vite, React Router, Axios, and Lucide icons.
   - Communicates exclusively with API Gateway (`http://localhost:8080`).

## Authentication & Request Flow

### Registration Flow
1. User submits the React Register form (`/register`).
2. Axios sends `POST http://localhost:8080/api/auth/register` with `{ name, email, password, phone }`.
3. API Gateway matches `Path=/api/auth/**` and forwards to an `auth-user-service` instance resolved from Eureka.
4. `AuthController` validates the DTO, `AuthService` checks email uniqueness (`409 Conflict` if duplicate), encodes the password with BCrypt, assigns `Role.CUSTOMER`, persists the `User` entity in `queueless_auth_db`, and returns `201 Created` with `UserResponse` (excluding password).

### Login & Session Flow
1. User submits the React Login form (`/login`).
2. Axios sends `POST http://localhost:8080/api/auth/login` with `{ email, password }`.
3. `AuthService` authenticates credentials via Spring Security `AuthenticationManager`.
4. `JwtService` signs a JWT containing `sub` (email), `userId`, `email`, and `role`.
5. `AuthController` returns:
   - `Set-Cookie: queueless_token=<jwt>; HttpOnly; SameSite=Lax; Path=/` (used automatically by the React browser client).
   - JSON body `{ token, tokenType: "Bearer", expiresIn, user }` (usable by Postman and future mobile clients).
6. `JwtAuthenticationFilter` accepts either `Authorization: Bearer <token>` or the `queueless_token` HttpOnly cookie.

### Security & Token Storage Notes
- **Browser clients (React):** JWT is stored in an `HttpOnly` cookie (`queueless_token`) with `SameSite=Lax` so JavaScript cannot read the raw token (mitigating XSS token theft). In HTTPS production deployments, set `APP_COOKIE_SECURE=true`.
- **API clients (Postman):** Pass `Authorization: Bearer <token>` from the login response.
- **Role Enforcement:**
  - `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/logout`: Public
  - `GET /api/users/me`, `PUT /api/users/me`: Authenticated (`CUSTOMER`, `STAFF`, `ADMIN`)
  - `GET /api/users`: `ADMIN` only
  - Future `/api/staff/**`: `STAFF` or `ADMIN`
