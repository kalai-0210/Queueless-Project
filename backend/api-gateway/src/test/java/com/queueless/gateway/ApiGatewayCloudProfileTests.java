package com.queueless.gateway;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("cloud")
class ApiGatewayCloudProfileTests {

    private static HttpServer authStubServer;
    private static HttpServer appointmentStubServer;

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private RouteLocator routeLocator;

    @Autowired
    private Environment environment;

    @DynamicPropertySource
    static void registerCloudBackendUrls(DynamicPropertyRegistry registry) throws IOException {
        authStubServer = startStubServer("auth-user-service");
        appointmentStubServer = startStubServer("appointment-service");

        registry.add("AUTH_SERVICE_URL", () -> "http://localhost:" + authStubServer.getAddress().getPort());
        registry.add("APPOINTMENT_SERVICE_URL", () -> "http://localhost:" + appointmentStubServer.getAddress().getPort());
        registry.add("CORS_ALLOWED_ORIGINS", () -> "https://queueless-demo.vercel.app");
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
    void cloudProfileUsesStaticRoutesAndDisablesEurekaAndDiscoveryLocator() {
        assertThat(environment.getProperty("eureka.client.enabled")).isEqualTo("false");
        assertThat(environment.getProperty("spring.cloud.gateway.server.webflux.discovery.locator.enabled"))
                .isEqualTo("false");

        List<Route> routes = routeLocator.getRoutes().collectList().block();
        assertThat(routes).isNotNull().hasSize(7);
        assertThat(routes).allSatisfy(route -> assertThat(route.getUri().getScheme()).isEqualTo("http"));
    }

    @Test
    void cloudProfileForwardsRequestsToStaticBackendUrlsWithAuthAndCookies() {
        webTestClient.post()
                .uri("/api/auth/login")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("auth-user-service")
                .jsonPath("$.path").isEqualTo("/api/auth/login");

        webTestClient.get()
                .uri("/api/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer cloud-jwt")
                .header(HttpHeaders.COOKIE, "queueless_token=cloud-cookie")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("auth-user-service")
                .jsonPath("$.path").isEqualTo("/api/users/me")
                .jsonPath("$.authorization").isEqualTo("Bearer cloud-jwt")
                .jsonPath("$.cookie").isEqualTo("queueless_token=cloud-cookie");

        webTestClient.get()
                .uri("/api/services")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("appointment-service")
                .jsonPath("$.path").isEqualTo("/api/services");

        webTestClient.post()
                .uri("/api/staff/queue/call-next")
                .header(HttpHeaders.AUTHORIZATION, "Bearer staff-jwt")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("appointment-service")
                .jsonPath("$.path").isEqualTo("/api/staff/queue/call-next")
                .jsonPath("$.authorization").isEqualTo("Bearer staff-jwt");
    }

    @Test
    void cloudProfileExposesHealthButBlocksGatewayActuatorEndpoint() {
        webTestClient.get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus().isOk();

        webTestClient.get()
                .uri("/actuator/gateway/routes")
                .exchange()
                .expectStatus().isNotFound();
    }

    @Test
    void cloudProfileCorsAllowsConfiguredOriginWithCredentials() {
        webTestClient.options()
                .uri("/api/appointments/1/cancel")
                .header(HttpHeaders.ORIGIN, "https://queueless-demo.vercel.app")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, HttpMethod.PATCH.name())
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization,Content-Type")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://queueless-demo.vercel.app")
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true");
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
