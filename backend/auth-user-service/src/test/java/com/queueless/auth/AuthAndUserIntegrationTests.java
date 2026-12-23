package com.queueless.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.queueless.auth.dto.LoginRequest;
import com.queueless.auth.dto.RegisterRequest;
import com.queueless.auth.dto.UpdateProfileRequest;
import com.queueless.auth.entity.Role;
import com.queueless.auth.entity.User;
import com.queueless.auth.repository.UserRepository;
import com.queueless.auth.security.JwtService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthAndUserIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void registerCustomerEncryptsPasswordAndOmitsPasswordInResponse() throws Exception {
        RegisterRequest request = new RegisterRequest(
                "Aarav Sharma",
                "Aarav.Sharma@example.com",
                "SecurePass123",
                "+91 9876543210"
        );

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("Aarav Sharma"))
                .andExpect(jsonPath("$.email").value("aarav.sharma@example.com"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.password").doesNotExist());

        User saved = userRepository.findByEmailIgnoreCase("aarav.sharma@example.com").orElseThrow();
        assertThat(saved.getPassword()).isNotEqualTo("SecurePass123");
        assertThat(passwordEncoder.matches("SecurePass123", saved.getPassword())).isTrue();
    }

    @Test
    void duplicateEmailRegistrationIsRejected() throws Exception {
        RegisterRequest request = new RegisterRequest(
                "Priya Nair",
                "priya@example.com",
                "StrongPass123",
                "9876543211"
        );

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        RegisterRequest duplicate = new RegisterRequest(
                "Priya Duplicate",
                "PRIYA@example.com",
                "StrongPass123",
                "9876543212"
        );

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicate)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void invalidRegistrationFieldsReturn400ValidationErrors() throws Exception {
        RegisterRequest invalid = new RegisterRequest("", "not-an-email", "123", "abc");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.name").exists())
                .andExpect(jsonPath("$.validationErrors.email").exists())
                .andExpect(jsonPath("$.validationErrors.password").exists())
                .andExpect(jsonPath("$.validationErrors.phone").exists());
    }

    @Test
    void loginWithValidCredentialsReturnsJwtClaimsAndHttpOnlyCookie() throws Exception {
        registerTestUser("Maya Patel", "maya@example.com", "Password123!", Role.CUSTOMER);

        LoginRequest login = new LoginRequest("maya@example.com", "Password123!");

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(login)))
                .andExpect(status().isOk())
                .andExpect(cookie().exists("queueless_token"))
                .andExpect(cookie().httpOnly("queueless_token", true))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.email").value("maya@example.com"))
                .andExpect(jsonPath("$.user.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.user.password").doesNotExist())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = json.get("token").asText();
        Claims claims = jwtService.extractAllClaims(token);

        assertThat(claims.getSubject()).isEqualTo("maya@example.com");
        assertThat(claims.get("email", String.class)).isEqualTo("maya@example.com");
        assertThat(claims.get("role", String.class)).isEqualTo("CUSTOMER");
        assertThat(claims.get("userId", Long.class)).isNotNull();
    }

    @Test
    void loginWithIncorrectCredentialsFailsWith401() throws Exception {
        registerTestUser("Rohan Das", "rohan@example.com", "CorrectPass123", Role.CUSTOMER);

        LoginRequest badLogin = new LoginRequest("rohan@example.com", "WrongPass999");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badLogin)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void getMyProfileRequiresAuthAndWorksWithBearerOrCookie() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized());

        User user = registerTestUser("Kiran Rao", "kiran@example.com", "SecretPass123", Role.CUSTOMER);
        String token = jwtService.generateToken(user);

        // Bearer header check
        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("kiran@example.com"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        // HttpOnly cookie check
        mockMvc.perform(get("/api/users/me")
                        .cookie(new Cookie("queueless_token", token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("kiran@example.com"));

        // Update profile check
        UpdateProfileRequest update = new UpdateProfileRequest("Kiran Rao Updated", "+91 9998887776");
        mockMvc.perform(put("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Kiran Rao Updated"))
                .andExpect(jsonPath("$.phone").value("+91 9998887776"));
    }

    @Test
    void adminUserListingRejectsCustomerAndAllowsAdmin() throws Exception {
        User customer = registerTestUser("Cust User", "cust@example.com", "Pass12345", Role.CUSTOMER);
        User admin = registerTestUser("Admin User", "admin@example.com", "Pass12345", Role.ADMIN);

        String customerToken = jwtService.generateToken(customer);
        String adminToken = jwtService.generateToken(admin);

        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void tamperedAndExpiredJwtsAreRejectedWith401() throws Exception {
        User customer = registerTestUser("Token User", "tokenuser@example.com", "SecretPass123", Role.CUSTOMER);
        String validToken = jwtService.generateToken(customer);
        String tamperedToken = validToken.substring(0, validToken.length() - 2) + "YY";

        String expiredToken = Jwts.builder()
                .subject(customer.getEmail())
                .claim("userId", customer.getId())
                .claim("email", customer.getEmail())
                .claim("role", customer.getRole().name())
                .issuedAt(new Date(System.currentTimeMillis() - 60_000L))
                .expiration(new Date(System.currentTimeMillis() - 10_000L))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                .compact();

        for (String badToken : new String[]{tamperedToken, expiredToken, "malformed.jwt"}) {
            mockMvc.perform(get("/api/users/me")
                            .header("Authorization", "Bearer " + badToken))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(get("/api/users")
                            .header("Authorization", "Bearer " + badToken))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void registrationIgnoresPrivilegedRolesAndAssignsCustomer() throws Exception {
        String adminRolePayload = """
                {
                  "name": "Attempted Admin",
                  "email": "escalate.admin@example.com",
                  "password": "StrongPass123",
                  "phone": "9876543210",
                  "role": "ADMIN"
                }
                """;
        String staffRolePayload = """
                {
                  "name": "Attempted Staff",
                  "email": "escalate.staff@example.com",
                  "password": "StrongPass123",
                  "phone": "9876543211",
                  "role": "STAFF"
                }
                """;

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adminRolePayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(staffRolePayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        assertThat(userRepository.findByEmailIgnoreCase("escalate.admin@example.com")
                .orElseThrow().getRole()).isEqualTo(Role.CUSTOMER);
        assertThat(userRepository.findByEmailIgnoreCase("escalate.staff@example.com")
                .orElseThrow().getRole()).isEqualTo(Role.CUSTOMER);
    }

    @Test
    void staffCannotAccessAdminUsersListingAndLogoutClearsCookie() throws Exception {
        User staff = registerTestUser("Staff User", "staffuser@example.com", "StaffPass123", Role.STAFF);
        String staffToken = jwtService.generateToken(staff);

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("STAFF"));

        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isOk())
                .andExpect(cookie().exists("queueless_token"))
                .andExpect(cookie().httpOnly("queueless_token", true))
                .andExpect(cookie().maxAge("queueless_token", 0))
                .andExpect(jsonPath("$.message", containsString("Logged out")));
    }

    @Test
    void unmappedAuthEndpointReturnsStructured404WhenAuthenticated() throws Exception {
        User customer = registerTestUser("Route User", "routeuser@example.com", "RoutePass123", Role.CUSTOMER);
        String token = jwtService.generateToken(customer);

        mockMvc.perform(get("/api/users/nonexistent-endpoint"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/users/nonexistent-endpoint")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private User registerTestUser(String name, String email, String rawPassword, Role role) {
        User user = new User(name, email, passwordEncoder.encode(rawPassword), "9876543210", role);
        return userRepository.save(user);
    }
}
