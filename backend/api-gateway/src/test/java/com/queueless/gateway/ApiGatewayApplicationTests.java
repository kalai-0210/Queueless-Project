package com.queueless.gateway;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "eureka.client.enabled=false"
        }
)
class ApiGatewayApplicationTests {

    private static HttpServer authStubServer;
    private static HttpServer appointmentStubServer;

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private RouteLocator routeLocator;

    @DynamicPropertySource
    static void registerDiscoveryInstances(DynamicPropertyRegistry registry) throws IOException {
        authStubServer = startStubServer("auth-user-service");
        appointmentStubServer = startStubServer("appointment-service");

        registry.add(
                "spring.cloud.discovery.client.simple.instances.auth-user-service[0].uri",
                () -> "http://localhost:" + authStubServer.getAddress().getPort()
        );
        registry.add(
                "spring.cloud.discovery.client.simple.instances.appointment-service[0].uri",
                () -> "http://localhost:" + appointmentStubServer.getAddress().getPort()
        );
    }

    @AfterAll
    static void stopStubServers() {
        if (authStubServer != null) {
            authStubServer.stop(0);
        }
        if (appointmentStubServer != null) {
            appointmentStubServer.stop(0);
        }
    }

    @Test
    void configuredRoutesIncludeAuthAndAppointmentServices() {
        List<String> routeIds = routeLocator.getRoutes()
                .map(route -> route.getId())
                .collectList()
                .block();

        assertThat(routeIds).contains(
                "auth-user-service-auth",
                "auth-user-service-users",
                "appointment-service-services",
                "appointment-service-appointments",
                "appointment-service-admin",
                "appointment-service-staff",
                "appointment-service-notifications"
        );
    }

    @Test
    void serviceAndAppointmentAndAdminRoutesForwardToAppointmentServiceWithHeadersAndCookies() {
        webTestClient.get()
                .uri("/api/services")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("appointment-service")
                .jsonPath("$.path").isEqualTo("/api/services");

        webTestClient.post()
                .uri("/api/appointments")
                .header(HttpHeaders.AUTHORIZATION, "Bearer sample-jwt-token")
                .cookie("queueless_token", "cookie-jwt-value")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"serviceId\":1}")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("appointment-service")
                .jsonPath("$.path").isEqualTo("/api/appointments")
                .jsonPath("$.authorization").isEqualTo("Bearer sample-jwt-token")
                .jsonPath("$.cookie").isEqualTo("queueless_token=cookie-jwt-value");

        webTestClient.get()
                .uri("/api/admin/services")
                .header(HttpHeaders.AUTHORIZATION, "Bearer admin-jwt-token")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("appointment-service")
                .jsonPath("$.path").isEqualTo("/api/admin/services")
                .jsonPath("$.authorization").isEqualTo("Bearer admin-jwt-token");
    }

    @Test
    void staffRouteForwardsToAppointmentServiceWithAuthorizationAndCookies() {
        webTestClient.get()
                .uri("/api/staff/appointments")
                .header(HttpHeaders.AUTHORIZATION, "Bearer staff-jwt-token")
                .cookie("queueless_token", "staff-cookie-jwt")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("appointment-service")
                .jsonPath("$.path").isEqualTo("/api/staff/appointments")
                .jsonPath("$.authorization").isEqualTo("Bearer staff-jwt-token")
                .jsonPath("$.cookie").isEqualTo("queueless_token=staff-cookie-jwt");

        webTestClient.get()
                .uri("/api/notifications/my")
                .header(HttpHeaders.AUTHORIZATION, "Bearer customer-jwt-token")
                .cookie("queueless_token", "customer-cookie-jwt")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("appointment-service")
                .jsonPath("$.path").isEqualTo("/api/notifications/my")
                .jsonPath("$.authorization").isEqualTo("Bearer customer-jwt-token")
                .jsonPath("$.cookie").isEqualTo("queueless_token=customer-cookie-jwt");

        webTestClient.post()
                .uri("/api/staff/queue/call-next")
                .header(HttpHeaders.AUTHORIZATION, "Bearer staff-jwt-token")
                .cookie("queueless_token", "staff-cookie-jwt")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"serviceId\":1,\"date\":\"2026-12-23\"}")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("appointment-service")
                .jsonPath("$.path").isEqualTo("/api/staff/queue/call-next")
                .jsonPath("$.authorization").isEqualTo("Bearer staff-jwt-token")
                .jsonPath("$.cookie").isEqualTo("queueless_token=staff-cookie-jwt");

        webTestClient.get()
                .uri("/api/admin/queue/summary?date=2026-12-23")
                .header(HttpHeaders.AUTHORIZATION, "Bearer admin-jwt-token")
                .cookie("queueless_token", "admin-cookie-jwt")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("appointment-service")
                .jsonPath("$.path").isEqualTo("/api/admin/queue/summary")
                .jsonPath("$.authorization").isEqualTo("Bearer admin-jwt-token")
                .jsonPath("$.cookie").isEqualTo("queueless_token=admin-cookie-jwt");

        webTestClient.get()
                .uri("/api/admin/analytics/reports?startDate=2026-12-20&endDate=2026-12-23")
                .header(HttpHeaders.AUTHORIZATION, "Bearer admin-jwt-token")
                .cookie("queueless_token", "admin-cookie-jwt")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("appointment-service")
                .jsonPath("$.path").isEqualTo("/api/admin/analytics/reports")
                .jsonPath("$.authorization").isEqualTo("Bearer admin-jwt-token")
                .jsonPath("$.cookie").isEqualTo("queueless_token=admin-cookie-jwt");

        webTestClient.patch()
                .uri("/api/staff/appointments/1/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer staff-jwt-token")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"status\":\"CONFIRMED\"}")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("appointment-service")
                .jsonPath("$.path").isEqualTo("/api/staff/appointments/1/status")
                .jsonPath("$.authorization").isEqualTo("Bearer staff-jwt-token");
    }

    @Test
    void authRoutesContinueForwardingToAuthUserService() {
        webTestClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"email\":\"user@example.com\",\"password\":\"pass\"}")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("auth-user-service")
                .jsonPath("$.path").isEqualTo("/api/auth/login");

        webTestClient.get()
                .uri("/api/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer user-jwt")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("auth-user-service")
                .jsonPath("$.path").isEqualTo("/api/users/me")
                .jsonPath("$.authorization").isEqualTo("Bearer user-jwt");
    }

    @Test
    void corsPreflightAllowsReactFrontendAndRequiredMethods() {
        webTestClient.options()
                .uri("/api/appointments/1/cancel")
                .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, HttpMethod.PATCH.name())
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization,Content-Type")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173")
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true")
                .expectHeader().value(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS,
                        methods -> assertThat(methods).contains("PATCH"));
    }

    @Test
    void unknownRouteReturnsStructured404Json() {
        webTestClient.get()
                .uri("/api/nonexistent-route")
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.status").isEqualTo(404)
                .jsonPath("$.path").isEqualTo("/api/nonexistent-route");
    }

    private static HttpServer startStubServer(String serviceName) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getRawPath();
            String auth = exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION);
            String cookie = exchange.getRequestHeaders().getFirst(HttpHeaders.COOKIE);

            String json = String.format(
                    "{\"service\":\"%s\",\"path\":\"%s\",\"authorization\":\"%s\",\"cookie\":\"%s\"}",
                    serviceName,
                    path,
                    auth != null ? auth : "",
                    cookie != null ? cookie : ""
            );
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        return server;
    }
}
