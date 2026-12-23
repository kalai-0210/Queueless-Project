package com.queueless.appointment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.queueless.appointment.config.JwtProperties;
import com.queueless.appointment.dto.AppointmentResponse;
import com.queueless.appointment.dto.CallNextTokenRequest;
import com.queueless.appointment.dto.CreateAppointmentRequest;
import com.queueless.appointment.dto.QueueTokenResponse;
import com.queueless.appointment.dto.ServiceRequest;
import com.queueless.appointment.dto.ServiceStatusRequest;
import com.queueless.appointment.dto.UpdateAppointmentStatusRequest;
import com.queueless.appointment.dto.UpdateTokenStatusRequest;
import com.queueless.appointment.entity.Appointment;
import com.queueless.appointment.entity.AppointmentStatus;
import com.queueless.appointment.entity.CustomerNotification;
import com.queueless.appointment.entity.NotificationType;
import com.queueless.appointment.entity.QueueToken;
import com.queueless.appointment.entity.ServiceOffering;
import com.queueless.appointment.entity.TokenStatus;
import com.queueless.appointment.exception.QueueConflictException;
import com.queueless.appointment.repository.AppointmentRepository;
import com.queueless.appointment.repository.CustomerNotificationRepository;
import com.queueless.appointment.repository.QueueCounterRepository;
import com.queueless.appointment.repository.QueueTokenRepository;
import com.queueless.appointment.repository.ServiceOfferingRepository;
import com.queueless.appointment.security.AuthenticatedUser;
import com.queueless.appointment.service.AppointmentService;
import com.queueless.appointment.service.StaffQueueService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AppointmentServiceIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ServiceOfferingRepository serviceRepository;

    @Autowired
    private AppointmentRepository appointmentRepository;

    @Autowired
    private QueueTokenRepository queueTokenRepository;

    @Autowired
    private QueueCounterRepository queueCounterRepository;

    @Autowired
    private CustomerNotificationRepository notificationRepository;

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private StaffQueueService staffQueueService;

    @Autowired
    private JwtProperties jwtProperties;

    private String customer1Token;
    private String customer2Token;
    private String staffToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        notificationRepository.deleteAll();
        queueTokenRepository.deleteAll();
        appointmentRepository.deleteAll();
        queueCounterRepository.deleteAll();
        serviceRepository.deleteAll();

        customer1Token = createJwt(101L, "customer1@example.com", "CUSTOMER", 3600_000L);
        customer2Token = createJwt(102L, "customer2@example.com", "CUSTOMER", 3600_000L);
        staffToken = createJwt(201L, "staff@example.com", "STAFF", 3600_000L);
        adminToken = createJwt(301L, "admin@example.com", "ADMIN", 3600_000L);
    }

    @Test
    void adminCanCreateUpdateAndToggleService() throws Exception {
        ServiceRequest createRequest = new ServiceRequest(
                "Doctor Consultation",
                "General physician consultation and follow-up.",
                20
        );

        MvcResult createResult = mockMvc.perform(post("/api/services")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("Doctor Consultation"))
                .andExpect(jsonPath("$.durationMinutes").value(20))
                .andExpect(jsonPath("$.isActive").value(true))
                .andReturn();

        Long serviceId = objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asLong();

        // Duplicate name rejected
        mockMvc.perform(post("/api/services")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isConflict());

        // Update service
        ServiceRequest updateRequest = new ServiceRequest(
                "General Doctor Consultation",
                "Updated medical consultation description.",
                25
        );
        mockMvc.perform(put("/api/services/" + serviceId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("General Doctor Consultation"))
                .andExpect(jsonPath("$.durationMinutes").value(25));

        // Deactivate service
        mockMvc.perform(patch("/api/services/" + serviceId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ServiceStatusRequest(false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));
    }

    @Test
    void publicServiceListingReturnsOnlyActiveServices() throws Exception {
        ServiceOffering active = serviceRepository.save(
                new ServiceOffering("Bank Account Services", "Account opening and KYC updates.", 30, true)
        );
        ServiceOffering inactive = serviceRepository.save(
                new ServiceOffering("Legacy Counter", "Temporarily closed counter.", 15, false)
        );

        mockMvc.perform(get("/api/services"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Bank Account Services"));

        mockMvc.perform(get("/api/services/" + active.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Bank Account Services"));

        // Inactive service must not be publicly accessible
        mockMvc.perform(get("/api/services/" + inactive.getId()))
                .andExpect(status().isNotFound());

        // Admin listing includes both active and inactive
        mockMvc.perform(get("/api/admin/services")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void customerAndUnauthenticatedRequestsAreAuthorizedCorrectly() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Customer Support", "Billing and order desk.", 15, true)
        );

        // Unauthenticated requests to private endpoints return 401
        mockMvc.perform(get("/api/appointments/my"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ServiceRequest("New Service", "Valid description.", 15))))
                .andExpect(status().isUnauthorized());

        // Expired JWT rejected with 401
        String expiredToken = createJwt(101L, "customer1@example.com", "CUSTOMER", -10_000L);
        mockMvc.perform(get("/api/appointments/my")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());

        // Customer cannot access admin endpoints
        mockMvc.perform(post("/api/services")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ServiceRequest("Unauthorized Service", "Should fail.", 15))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/services/" + service.getId())
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ServiceRequest("Updated", "Should fail.", 20))))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/services/" + service.getId() + "/status")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ServiceStatusRequest(false))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/services")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/appointments")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isForbidden());

        // Staff and Admin cannot book via customer-only endpoint
        CreateAppointmentRequest booking = new CreateAppointmentRequest(
                service.getId(), LocalDate.now().plusDays(1), LocalTime.of(10, 30), "General check"
        );
        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(booking)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(booking)))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerCanBookAppointmentWithUniqueReferenceAndJwtIdentity() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("General Enquiry", "Front desk enquiry.", 10, true)
        );

        // Even if payload includes a spoofed customerId field, backend ignores it and uses JWT userId=101
        String payloadWithExtraCustomerId = """
                {
                  "customerId": 999,
                  "serviceId": %d,
                  "appointmentDate": "%s",
                  "preferredTime": "11:00",
                  "purpose": "Passport document verification"
                }
                """.formatted(service.getId(), LocalDate.now().plusDays(2));

        MvcResult result = mockMvc.perform(post("/api/appointments")
                        .cookie(new Cookie("queueless_token", customer1Token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadWithExtraCustomerId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.customerId").value(101))
                .andExpect(jsonPath("$.serviceId").value(service.getId()))
                .andExpect(jsonPath("$.serviceName").value("General Enquiry"))
                .andExpect(jsonPath("$.status").value("BOOKED"))
                .andExpect(jsonPath("$.appointmentReference").isNotEmpty())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(json.get("appointmentReference").asText()).startsWith("QL-");
    }

    @Test
    void invalidAndInactiveServicesAreRejectedWhenBooking() throws Exception {
        ServiceOffering inactiveService = serviceRepository.save(
                new ServiceOffering("Closed Desk", "Not accepting bookings.", 15, false)
        );

        CreateAppointmentRequest nonExistent = new CreateAppointmentRequest(
                99999L, LocalDate.now().plusDays(1), LocalTime.of(9, 30), "Check"
        );
        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(nonExistent)))
                .andExpect(status().isNotFound());

        CreateAppointmentRequest inactiveRequest = new CreateAppointmentRequest(
                inactiveService.getId(), LocalDate.now().plusDays(1), LocalTime.of(9, 30), "Check"
        );
        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(inactiveRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Service 'Closed Desk' is currently inactive and cannot be booked"));
    }

    @Test
    void pastAppointmentDatesAreRejected() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Doctor Consultation", "Physician visit.", 20, true)
        );

        CreateAppointmentRequest pastBooking = new CreateAppointmentRequest(
                service.getId(), LocalDate.now().minusDays(1), LocalTime.of(14, 0), "Past date check"
        );

        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(pastBooking)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Appointment date cannot be in the past"));
    }

    @Test
    void customerOwnershipIsEnforcedForViewingAndCancellingAppointments() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Bank Account Services", "Personal banking.", 30, true)
        );

        Appointment c1Later = saveAppointment(101L, service, LocalDate.now().plusDays(3), LocalTime.of(15, 0), AppointmentStatus.BOOKED);
        Appointment c1Earlier = saveAppointment(101L, service, LocalDate.now().plusDays(1), LocalTime.of(9, 0), AppointmentStatus.CONFIRMED);
        Appointment c2Appt = saveAppointment(102L, service, LocalDate.now().plusDays(2), LocalTime.of(11, 0), AppointmentStatus.BOOKED);

        // Customer 1 sees only own appointments sorted ascending by date
        mockMvc.perform(get("/api/appointments/my")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(c1Earlier.getId()))
                .andExpect(jsonPath("$[1].id").value(c1Later.getId()));

        // Customer 1 can view own appointment
        mockMvc.perform(get("/api/appointments/" + c1Earlier.getId())
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(101));

        // Customer 1 cannot view or cancel Customer 2's appointment
        mockMvc.perform(get("/api/appointments/" + c2Appt.getId())
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/appointments/" + c2Appt.getId() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isForbidden());
    }

    @Test
    void eligibleAppointmentsCanBeCancelledWhileCompletedOrCancelledAreRejected() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Customer Support", "Support desk.", 15, true)
        );

        Appointment booked = saveAppointment(101L, service, LocalDate.now().plusDays(1), LocalTime.of(10, 0), AppointmentStatus.BOOKED);
        Appointment confirmed = saveAppointment(101L, service, LocalDate.now().plusDays(2), LocalTime.of(11, 0), AppointmentStatus.CONFIRMED);
        Appointment completed = saveAppointment(101L, service, LocalDate.now(), LocalTime.of(9, 0), AppointmentStatus.COMPLETED);

        // Customer cancels own BOOKED appointment
        mockMvc.perform(patch("/api/appointments/" + booked.getId() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        // Re-cancelling already cancelled appointment fails
        mockMvc.perform(patch("/api/appointments/" + booked.getId() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("This appointment is already cancelled"));

        // Cancelling COMPLETED appointment fails
        mockMvc.perform(patch("/api/appointments/" + completed.getId() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Completed appointments cannot be cancelled"));

        // Admin can cancel a customer's eligible appointment
        mockMvc.perform(patch("/api/appointments/" + confirmed.getId() + "/cancel")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void adminCanViewAndFilterAllAppointments() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Doctor Consultation", "Medical visit.", 20, true)
        );
        ServiceOffering support = serviceRepository.save(
                new ServiceOffering("Customer Support", "Support desk.", 15, true)
        );

        LocalDate targetDate = LocalDate.now().plusDays(4);
        Appointment a1 = saveAppointment(101L, service, targetDate, LocalTime.of(10, 0), AppointmentStatus.BOOKED);
        saveAppointment(102L, service, targetDate, LocalTime.of(12, 0), AppointmentStatus.CANCELLED);
        saveAppointment(102L, support, LocalDate.now().plusDays(5), LocalTime.of(14, 0), AppointmentStatus.BOOKED);

        // Admin views all appointments
        mockMvc.perform(get("/api/admin/appointments")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));

        // Admin filters by date, status, and serviceId
        mockMvc.perform(get("/api/admin/appointments")
                        .param("date", targetDate.toString())
                        .param("status", "BOOKED")
                        .param("serviceId", service.getId().toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(a1.getId()));

        // Admin filters by serviceId only
        mockMvc.perform(get("/api/admin/appointments")
                        .param("serviceId", support.getId().toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].serviceName").value("Customer Support"));

        // Admin can view any customer's appointment details
        mockMvc.perform(get("/api/appointments/" + a1.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(101));

        // Admin can update appointment status through the status endpoint
        mockMvc.perform(patch("/api/staff/appointments/" + a1.getId() + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    void staffPermissionsAreEnforcedAcrossStaffCustomerAndAdminEndpoints() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Doctor Consultation", "Medical visit.", 20, true)
        );
        Appointment appointment = saveAppointment(101L, service, LocalDate.now().plusDays(1), LocalTime.of(10, 0), AppointmentStatus.BOOKED);

        // Unauthenticated requests to staff endpoints are rejected (401)
        mockMvc.perform(get("/api/staff/appointments"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/api/staff/appointments/" + appointment.getId() + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED))))
                .andExpect(status().isUnauthorized());

        // CUSTOMER cannot access staff endpoints (403)
        mockMvc.perform(get("/api/staff/appointments")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/staff/appointments/" + appointment.getId() + "/status")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED))))
                .andExpect(status().isForbidden());

        // STAFF cannot access admin-only endpoints (403)
        mockMvc.perform(get("/api/admin/appointments")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/services")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/services")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ServiceRequest("Staff Blocked", "Should fail.", 15))))
                .andExpect(status().isForbidden());

        // STAFF can view any appointment details and cancel via shared endpoint
        mockMvc.perform(get("/api/appointments/" + appointment.getId())
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(101));

        // ADMIN is also permitted on /api/staff/appointments
        mockMvc.perform(get("/api/staff/appointments")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void staffCanListAndFilterAppointmentsByDateStatusAndService() throws Exception {
        ServiceOffering doctor = serviceRepository.save(
                new ServiceOffering("Doctor Consultation", "Medical visit.", 20, true)
        );
        ServiceOffering support = serviceRepository.save(
                new ServiceOffering("Customer Support", "Support desk.", 15, true)
        );

        LocalDate today = LocalDate.now();
        LocalDate tomorrow = today.plusDays(1);

        Appointment a1 = saveAppointment(101L, doctor, today, LocalTime.of(9, 0), AppointmentStatus.BOOKED);
        Appointment a2 = saveAppointment(102L, doctor, today, LocalTime.of(11, 0), AppointmentStatus.CONFIRMED);
        saveAppointment(101L, support, today, LocalTime.of(10, 0), AppointmentStatus.BOOKED);
        saveAppointment(102L, doctor, tomorrow, LocalTime.of(14, 0), AppointmentStatus.BOOKED);

        // Unfiltered list returns all 4 sorted by date then time
        mockMvc.perform(get("/api/staff/appointments")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].id").value(a1.getId()));

        // Filter by date only
        mockMvc.perform(get("/api/staff/appointments")
                        .param("date", today.toString())
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));

        // Filter by status only
        mockMvc.perform(get("/api/staff/appointments")
                        .param("status", "CONFIRMED")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(a2.getId()));

        // Filter by serviceId only
        mockMvc.perform(get("/api/staff/appointments")
                        .param("serviceId", support.getId().toString())
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].serviceName").value("Customer Support"));

        // Combined filter: date + status + serviceId
        mockMvc.perform(get("/api/staff/appointments")
                        .param("date", today.toString())
                        .param("status", "BOOKED")
                        .param("serviceId", doctor.getId().toString())
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(a1.getId()));
    }

    @Test
    void staffValidAppointmentStatusTransitionsSucceed() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Bank Account Services", "Personal banking.", 30, true)
        );

        Appointment flowAppt = saveAppointment(101L, service, LocalDate.now(), LocalTime.of(10, 0), AppointmentStatus.BOOKED);
        Appointment cancelFromBooked = saveAppointment(102L, service, LocalDate.now(), LocalTime.of(11, 0), AppointmentStatus.BOOKED);
        Appointment cancelFromConfirmed = saveAppointment(102L, service, LocalDate.now(), LocalTime.of(12, 0), AppointmentStatus.CONFIRMED);

        // BOOKED -> CONFIRMED
        mockMvc.perform(patch("/api/staff/appointments/" + flowAppt.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        // CONFIRMED -> COMPLETED
        mockMvc.perform(patch("/api/staff/appointments/" + flowAppt.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateAppointmentStatusRequest(AppointmentStatus.COMPLETED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // BOOKED -> CANCELLED
        mockMvc.perform(patch("/api/staff/appointments/" + cancelFromBooked.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateAppointmentStatusRequest(AppointmentStatus.CANCELLED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        // CONFIRMED -> CANCELLED via /api/appointments/{id}/cancel as STAFF
        mockMvc.perform(patch("/api/appointments/" + cancelFromConfirmed.getId() + "/cancel")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void staffInvalidAppointmentStatusTransitionsAreRejected() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("General Enquiry", "Front desk.", 10, true)
        );

        Appointment booked = saveAppointment(101L, service, LocalDate.now(), LocalTime.of(9, 30), AppointmentStatus.BOOKED);
        Appointment confirmed = saveAppointment(101L, service, LocalDate.now(), LocalTime.of(10, 30), AppointmentStatus.CONFIRMED);
        Appointment completed = saveAppointment(101L, service, LocalDate.now(), LocalTime.of(11, 30), AppointmentStatus.COMPLETED);
        Appointment cancelled = saveAppointment(101L, service, LocalDate.now(), LocalTime.of(12, 30), AppointmentStatus.CANCELLED);

        // BOOKED -> COMPLETED (must confirm first)
        mockMvc.perform(patch("/api/staff/appointments/" + booked.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateAppointmentStatusRequest(AppointmentStatus.COMPLETED))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Appointment must be confirmed before it can be marked as completed"));

        // BOOKED -> BOOKED (same status)
        mockMvc.perform(patch("/api/staff/appointments/" + booked.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateAppointmentStatusRequest(AppointmentStatus.BOOKED))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Appointment is already in status BOOKED"));

        // CONFIRMED -> BOOKED (cannot revert)
        mockMvc.perform(patch("/api/staff/appointments/" + confirmed.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateAppointmentStatusRequest(AppointmentStatus.BOOKED))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Confirmed appointments cannot be reverted to BOOKED"));

        // COMPLETED -> CANCELLED (immutable terminal state)
        mockMvc.perform(patch("/api/staff/appointments/" + completed.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateAppointmentStatusRequest(AppointmentStatus.CANCELLED))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Completed appointments cannot be modified"));

        // CANCELLED -> CONFIRMED (immutable terminal state)
        mockMvc.perform(patch("/api/staff/appointments/" + cancelled.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Cancelled appointments cannot be modified"));

        // Missing status payload -> 400 validation error
        mockMvc.perform(patch("/api/staff/appointments/" + booked.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.status").exists());

        // Non-existent appointment -> 404
        mockMvc.perform(patch("/api/staff/appointments/999999/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED))))
                .andExpect(status().isNotFound());
    }

    @Test
    void firstAndSequentialTokensAreGeneratedPerServiceAndDate() throws Exception {
        ServiceOffering doctor = serviceRepository.save(
                new ServiceOffering("Doctor Consultation", "Physician visit.", 20, true)
        );
        ServiceOffering support = serviceRepository.save(
                new ServiceOffering("Customer Support", "Support desk.", 15, true)
        );

        LocalDate dayOne = LocalDate.now().plusDays(1);
        LocalDate dayTwo = LocalDate.now().plusDays(2);

        // First booking for Doctor on dayOne -> 001
        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAppointmentRequest(doctor.getId(), dayOne, LocalTime.of(9, 0), "Visit 1"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andExpect(jsonPath("$.tokenStatus").value("WAITING"));

        // Second & third bookings for Doctor on dayOne -> 002, 003
        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAppointmentRequest(doctor.getId(), dayOne, LocalTime.of(9, 30), "Visit 2"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenNumber").value("002"))
                .andExpect(jsonPath("$.tokenStatus").value("WAITING"));

        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAppointmentRequest(doctor.getId(), dayOne, LocalTime.of(10, 0), "Visit 3"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenNumber").value("003"));

        // Different service (Support) on same dayOne -> independent sequence starts at 001
        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAppointmentRequest(support.getId(), dayOne, LocalTime.of(10, 30), "Support visit"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andExpect(jsonPath("$.tokenStatus").value("WAITING"));

        // Same service (Doctor) on different date (dayTwo) -> independent sequence starts at 001
        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAppointmentRequest(doctor.getId(), dayTwo, LocalTime.of(11, 0), "Next day visit"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andExpect(jsonPath("$.tokenStatus").value("WAITING"));
    }

    @Test
    void concurrentBookingsAllocateUniqueSequentialTokensWithoutDuplicates() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Bank Account Services", "Personal banking.", 30, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(3);
        int concurrentCount = 6;

        ExecutorService pool = Executors.newFixedThreadPool(concurrentCount);
        CountDownLatch readyLatch = new CountDownLatch(concurrentCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<AppointmentResponse>> futures = new ArrayList<>();

        for (int i = 0; i < concurrentCount; i++) {
            final long userId = 100L + i;
            final LocalTime slot = LocalTime.of(9 + i, 0);
            Callable<AppointmentResponse> task = () -> {
                readyLatch.countDown();
                startLatch.await();
                return appointmentService.bookAppointment(
                        new CreateAppointmentRequest(service.getId(), targetDate, slot, "Concurrent booking " + userId),
                        new AuthenticatedUser(userId, "user" + userId + "@example.com", "CUSTOMER")
                );
            };
            futures.add(pool.submit(task));
        }

        readyLatch.await();
        startLatch.countDown();

        Set<String> tokens = new HashSet<>();
        for (Future<AppointmentResponse> future : futures) {
            AppointmentResponse response = future.get();
            assertThat(response.tokenNumber()).isNotNull();
            assertThat(response.tokenStatus()).isEqualTo(TokenStatus.WAITING);
            tokens.add(response.tokenNumber());
        }
        pool.shutdown();

        assertThat(tokens).containsExactlyInAnyOrder("001", "002", "003", "004", "005", "006");
        assertThat(queueTokenRepository.count()).isEqualTo(concurrentCount);
    }

    @Test
    void cancelledAppointmentPreservesTokenAndDoesNotReuseItsNumber() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Doctor Consultation", "Physician visit.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(4);

        MvcResult firstRes = mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Booking 1"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andReturn();
        Long firstId = objectMapper.readTree(firstRes.getResponse().getContentAsString()).get("id").asLong();

        MvcResult secondRes = mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 0), "Booking 2"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenNumber").value("002"))
                .andReturn();
        Long secondId = objectMapper.readTree(secondRes.getResponse().getContentAsString()).get("id").asLong();

        // Cancel second appointment -> token 002 is preserved with CANCELLED token status
        mockMvc.perform(patch("/api/appointments/" + secondId + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.tokenNumber").value("002"))
                .andExpect(jsonPath("$.tokenStatus").value("CANCELLED"));

        // Next booking must get 003, never reusing 002
        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(11, 0), "Booking 3"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenNumber").value("003"))
                .andExpect(jsonPath("$.tokenStatus").value("WAITING"));

        // First token remains intact
        QueueToken firstToken = queueTokenRepository.findByAppointmentId(firstId).orElseThrow();
        assertThat(firstToken.getTokenNumber()).isEqualTo("001");
        assertThat(firstToken.getStatus()).isEqualTo(TokenStatus.WAITING);
    }

    @Test
    void legacyAppointmentsWithoutTokensWorkAndViewingDoesNotCreateNewTokens() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("General Enquiry", "Front desk.", 10, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(2);

        // Legacy appointment created directly without a QueueToken row
        Appointment legacy = saveAppointment(101L, service, targetDate, LocalTime.of(9, 0), AppointmentStatus.BOOKED);

        // Viewing legacy appointment works cleanly with null token fields
        mockMvc.perform(get("/api/appointments/" + legacy.getId())
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(legacy.getId()))
                .andExpect(jsonPath("$.tokenNumber").doesNotExist());

        // Legacy appointment appears in my appointments, staff appointments, and admin appointments
        mockMvc.perform(get("/api/appointments/my")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        // Legacy appointment can still be cancelled without errors
        mockMvc.perform(patch("/api/appointments/" + legacy.getId() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        // Now book a new appointment (generates 1 token) and view it repeatedly
        MvcResult bookedRes = mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 30), "New booking"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andReturn();
        Long bookedId = objectMapper.readTree(bookedRes.getResponse().getContentAsString()).get("id").asLong();

        long tokenCountBeforeReads = queueTokenRepository.count();
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/api/appointments/" + bookedId)
                            .header("Authorization", "Bearer " + customer1Token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.tokenNumber").value("001"))
                    .andExpect(jsonPath("$.tokenStatus").value("WAITING"));

            mockMvc.perform(get("/api/appointments/my")
                            .header("Authorization", "Bearer " + customer1Token))
                    .andExpect(status().isOk());
        }

        assertThat(queueTokenRepository.count()).isEqualTo(tokenCountBeforeReads);
    }

    @Test
    void staffQueueListingReturnsOrderedTokensGroupedByStatus() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Doctor Consultation", "General checkup.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        for (int i = 0; i < 4; i++) {
            mockMvc.perform(post("/api/appointments")
                            .header("Authorization", "Bearer " + customer1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9 + i, 0), "Visit " + i))))
                    .andExpect(status().isCreated());
        }

        List<QueueToken> tokens = queueTokenRepository.findByServiceIdAndAppointmentDateOrderBySequenceNumberAsc(
                service.getId(), targetDate);
        assertThat(tokens).hasSize(4);

        // Cancel token 002, complete 001, then call & serve 003 while 004 stays CONFIRMED + WAITING
        mockMvc.perform(patch("/api/appointments/" + tokens.get(1).getAppointment().getId() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk());
        confirmAppointmentAsStaff(tokens.get(0).getAppointment().getId());
        confirmAppointmentAsStaff(tokens.get(2).getAppointment().getId());
        confirmAppointmentAsStaff(tokens.get(3).getAppointment().getId());

        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andExpect(jsonPath("$.status").value("CALLED"));

        mockMvc.perform(patch("/api/staff/queue/tokens/" + tokens.get(0).getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.SERVING))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SERVING"));

        mockMvc.perform(patch("/api/staff/queue/tokens/" + tokens.get(0).getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.COMPLETED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("003"))
                .andExpect(jsonPath("$.status").value("CALLED"));

        mockMvc.perform(patch("/api/staff/queue/tokens/" + tokens.get(2).getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.SERVING))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SERVING"));

        mockMvc.perform(get("/api/staff/queue")
                        .param("serviceId", String.valueOf(service.getId()))
                        .param("date", targetDate.toString())
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceId").value(service.getId()))
                .andExpect(jsonPath("$.serviceName").value("Doctor Consultation"))
                .andExpect(jsonPath("$.currentServing.tokenNumber").value("003"))
                .andExpect(jsonPath("$.serving.length()").value(1))
                .andExpect(jsonPath("$.called.length()").value(0))
                .andExpect(jsonPath("$.waiting.length()").value(1))
                .andExpect(jsonPath("$.waiting[0].tokenNumber").value("004"))
                .andExpect(jsonPath("$.completed.length()").value(1))
                .andExpect(jsonPath("$.completed[0].tokenNumber").value("001"))
                .andExpect(jsonPath("$.cancelled.length()").value(1))
                .andExpect(jsonPath("$.cancelled[0].tokenNumber").value("002"))
                .andExpect(jsonPath("$.allTokens.length()").value(4))
                .andExpect(jsonPath("$.allTokens[0].tokenNumber").value("001"))
                .andExpect(jsonPath("$.allTokens[1].tokenNumber").value("002"))
                .andExpect(jsonPath("$.allTokens[2].tokenNumber").value("003"))
                .andExpect(jsonPath("$.allTokens[3].tokenNumber").value("004"));
    }

    @Test
    void staffCanCallNextTokenAndProgressThroughCalledServingCompleted() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Bank Counter", "Account operations.", 15, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 0), "KYC update"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenNumber").value("001"));

        mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 30), "New card"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenNumber").value("002"));

        // Invalid direct transition WAITING -> COMPLETED is rejected
        List<QueueToken> bankTokens = queueTokenRepository.findByServiceIdAndAppointmentDateOrderBySequenceNumberAsc(
                service.getId(), targetDate);
        QueueToken secondToken = bankTokens.get(1);
        mockMvc.perform(patch("/api/staff/queue/tokens/" + secondToken.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.COMPLETED))))
                .andExpect(status().isBadRequest());

        // Staff confirms 001 before Call Next
        confirmAppointmentAsStaff(bankTokens.get(0).getAppointment().getId());

        // Call next -> 001 becomes CALLED
        MvcResult callResult = mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andExpect(jsonPath("$.status").value("CALLED"))
                .andReturn();
        Long firstTokenId = objectMapper.readTree(callResult.getResponse().getContentAsString()).get("id").asLong();

        // CALLED -> SERVING
        mockMvc.perform(patch("/api/staff/queue/tokens/" + firstTokenId + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.SERVING))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SERVING"));

        // /api/staff/queue/serving returns 001
        mockMvc.perform(get("/api/staff/queue/serving")
                        .param("date", targetDate.toString())
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].tokenNumber").value("001"))
                .andExpect(jsonPath("$[0].serviceName").value("Bank Counter"));

        // SERVING -> COMPLETED
        mockMvc.perform(patch("/api/staff/queue/tokens/" + firstTokenId + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.COMPLETED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // COMPLETED cannot return to WAITING, CALLED, or SERVING
        for (TokenStatus illegalTarget : List.of(TokenStatus.WAITING, TokenStatus.CALLED, TokenStatus.SERVING)) {
            mockMvc.perform(patch("/api/staff/queue/tokens/" + firstTokenId + "/status")
                            .header("Authorization", "Bearer " + staffToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(illegalTarget))))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void staffCanCancelEligibleTokenAndCancelledTokenCannotReenterQueue() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Support Desk", "Technical support.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        MvcResult bookedRes = mockMvc.perform(post("/api/appointments")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(11, 0), "Device issue"))))
                .andExpect(status().isCreated())
                .andReturn();
        Long appointmentId = objectMapper.readTree(bookedRes.getResponse().getContentAsString()).get("id").asLong();
        QueueToken token = queueTokenRepository.findByAppointmentId(appointmentId).orElseThrow();
        confirmAppointmentAsStaff(appointmentId);

        // Call next -> CALLED, then staff cancels token -> both token & appointment become CANCELLED
        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/staff/queue/tokens/" + token.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.CANCELLED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.appointmentStatus").value("CANCELLED"));

        // Cancelled token cannot return to active queue
        for (TokenStatus illegalTarget : List.of(TokenStatus.WAITING, TokenStatus.CALLED, TokenStatus.SERVING)) {
            mockMvc.perform(patch("/api/staff/queue/tokens/" + token.getId() + "/status")
                            .header("Authorization", "Bearer " + staffToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(illegalTarget))))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void concurrentCallNextTokenPreventsTwoStaffActionsCallingSameToken() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Concurrent Desk", "Concurrency test.", 15, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse first = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "User 1"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse second = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "User 2"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        confirmAppointmentAsStaff(first.id());
        confirmAppointmentAsStaff(second.id());

        int threadCount = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    return staffQueueService.callNextToken(service.getId(), targetDate);
                } catch (QueueConflictException ex) {
                    return ex;
                }
            }));
        }

        ready.await();
        start.countDown();

        List<QueueTokenResponse> succeeded = new ArrayList<>();
        List<QueueConflictException> conflicts = new ArrayList<>();
        for (Future<Object> future : futures) {
            Object result = future.get();
            if (result instanceof QueueTokenResponse tokenResponse) {
                succeeded.add(tokenResponse);
            } else if (result instanceof QueueConflictException conflict) {
                conflicts.add(conflict);
            }
        }
        executor.shutdown();

        // Single-counter guarantee under concurrency: only ONE call succeeds for token 001; the second hits 409 Conflict
        assertThat(succeeded).hasSize(1);
        assertThat(succeeded.get(0).tokenNumber()).isEqualTo("001");
        assertThat(succeeded.get(0).status()).isEqualTo(TokenStatus.CALLED);
        assertThat(conflicts).hasSize(1);
        assertThat(conflicts.get(0).getMessage())
                .isEqualTo("Another customer is already being served or has been called for this service and date.");

        List<QueueToken> activeInDb = queueTokenRepository.findByServiceIdAndAppointmentDateOrderBySequenceNumberAsc(
                        service.getId(), targetDate).stream()
                .filter(t -> t.getStatus() == TokenStatus.CALLED || t.getStatus() == TokenStatus.SERVING)
                .toList();
        assertThat(activeInDb).hasSize(1);
        assertThat(queueTokenRepository.findByAppointmentId(second.id()).orElseThrow().getStatus())
                .isEqualTo(TokenStatus.WAITING);
        assertThat(notificationRepository.existsByAppointmentIdAndType(second.id(), NotificationType.TOKEN_CALLED))
                .isFalse();

        // Sequential HTTP call-next while 001 is still CALLED returns 409 Conflict
        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isConflict());
    }

    @Test
    void staffQueueApisRejectCustomerAdminAndUnauthenticatedAccess() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Security Test Service", "RBAC verification.", 15, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse booked = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 0), "Check"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        Long tokenId = queueTokenRepository.findByAppointmentId(booked.id()).orElseThrow().getId();

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/staff/queue")
                        .param("serviceId", String.valueOf(service.getId()))
                        .param("date", targetDate.toString()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/staff/queue/call-next")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isUnauthorized());

        // CUSTOMER and ADMIN -> 403 on all /api/staff/queue endpoints
        for (String unauthorizedJwt : List.of(customer1Token, adminToken)) {
            mockMvc.perform(get("/api/staff/queue")
                            .param("serviceId", String.valueOf(service.getId()))
                            .param("date", targetDate.toString())
                            .header("Authorization", "Bearer " + unauthorizedJwt))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/staff/queue/serving")
                            .param("date", targetDate.toString())
                            .header("Authorization", "Bearer " + unauthorizedJwt))
                    .andExpect(status().isForbidden());

            mockMvc.perform(post("/api/staff/queue/call-next")
                            .header("Authorization", "Bearer " + unauthorizedJwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                    .andExpect(status().isForbidden());

            mockMvc.perform(patch("/api/staff/queue/tokens/" + tokenId + "/status")
                            .header("Authorization", "Bearer " + unauthorizedJwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.CALLED))))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void customerLiveQueueCalculatesPositionAndExcludesCancelledAndCompletedTokens() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Doctor Consultation", "General checkup.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse a1 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Visit 1"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        AppointmentResponse a2 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "Visit 2"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse a3 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 0), "Visit 3"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        AppointmentResponse a4 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 30), "Visit 4"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        AppointmentResponse a5 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(11, 0), "Visit 5"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));

        // 001 -> CONFIRMED -> CALLED -> SERVING -> COMPLETED
        confirmAppointmentAsStaff(a1.id());
        QueueToken t1 = queueTokenRepository.findByAppointmentId(a1.id()).orElseThrow();
        staffQueueService.callNextToken(service.getId(), targetDate);
        staffQueueService.updateTokenStatus(t1.getId(), TokenStatus.SERVING);
        staffQueueService.updateTokenStatus(t1.getId(), TokenStatus.COMPLETED);

        // 002 -> CANCELLED by customer1
        mockMvc.perform(patch("/api/appointments/" + a2.id() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk());

        // 003 -> CONFIRMED -> CALLED -> SERVING (currently serving token)
        confirmAppointmentAsStaff(a3.id());
        QueueToken t3 = queueTokenRepository.findByAppointmentId(a3.id()).orElseThrow();
        staffQueueService.callNextToken(service.getId(), targetDate);
        staffQueueService.updateTokenStatus(t3.getId(), TokenStatus.SERVING);

        // Remaining WAITING tokens are 004 (customer2) and 005 (customer1).
        // customer1 calls /api/appointments/my/queue -> only sees active token 005,
        // with 1 WAITING token ahead (004), 2 total waiting (004 & 005), serving = "003", and no customerId leaked.
        mockMvc.perform(get("/api/appointments/my/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].appointmentId").value(a5.id()))
                .andExpect(jsonPath("$[0].tokenNumber").value("005"))
                .andExpect(jsonPath("$[0].tokenStatus").value("WAITING"))
                .andExpect(jsonPath("$[0].waitingTokensAhead").value(1))
                .andExpect(jsonPath("$[0].totalWaitingTokens").value(2))
                .andExpect(jsonPath("$[0].currentlyServingTokenNumber").value("003"))
                .andExpect(jsonPath("$[0].customerId").doesNotExist());

        // customer2 checking 004 specifically sees 0 waiting ahead and 2 total waiting
        mockMvc.perform(get("/api/appointments/" + a4.id() + "/queue")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("004"))
                .andExpect(jsonPath("$.tokenStatus").value("WAITING"))
                .andExpect(jsonPath("$.waitingTokensAhead").value(0))
                .andExpect(jsonPath("$.totalWaitingTokens").value(2))
                .andExpect(jsonPath("$.currentlyServingTokenNumber").value("003"));
    }

    @Test
    void customerLiveQueueReflectsTokenLifecycleAndEmptyActiveState() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Bank Desk", "Account opening.", 15, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse booked = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "New savings account"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        QueueToken token = queueTokenRepository.findByAppointmentId(booked.id()).orElseThrow();
        confirmAppointmentAsStaff(booked.id());

        // CALLED -> appears in /my/queue with CALLED status and 0 waiting ahead
        staffQueueService.callNextToken(service.getId(), targetDate);
        mockMvc.perform(get("/api/appointments/my/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].tokenStatus").value("CALLED"))
                .andExpect(jsonPath("$[0].waitingTokensAhead").value(0))
                .andExpect(jsonPath("$[0].totalWaitingTokens").value(0));

        // SERVING -> appears in /my/queue with SERVING status and currentlyServingTokenNumber = "001"
        staffQueueService.updateTokenStatus(token.getId(), TokenStatus.SERVING);
        mockMvc.perform(get("/api/appointments/my/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tokenStatus").value("SERVING"))
                .andExpect(jsonPath("$[0].currentlyServingTokenNumber").value("001"));

        // COMPLETED -> excluded from active /my/queue list (shows empty active state)
        staffQueueService.updateTokenStatus(token.getId(), TokenStatus.COMPLETED);
        mockMvc.perform(get("/api/appointments/my/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Individual lookup still shows COMPLETED token status safely
        mockMvc.perform(get("/api/appointments/" + booked.id() + "/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.waitingTokensAhead").value(0));
    }

    @Test
    void customerLiveQueueEnforcesOwnershipAndCustomerOnlyAccess() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Privacy Clinic", "Private consultation.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse customer1Appt = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 0), "Private visit"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));

        // Another customer cannot view customer1's appointment queue details -> 403
        mockMvc.perform(get("/api/appointments/" + customer1Appt.id() + "/queue")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isForbidden());

        // Unauthenticated requests -> 401
        mockMvc.perform(get("/api/appointments/my/queue"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/appointments/" + customer1Appt.id() + "/queue"))
                .andExpect(status().isUnauthorized());

        // STAFF and ADMIN -> 403 on customer-only live queue endpoints
        for (String nonCustomerJwt : List.of(staffToken, adminToken)) {
            mockMvc.perform(get("/api/appointments/my/queue")
                            .header("Authorization", "Bearer " + nonCustomerJwt))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/appointments/" + customer1Appt.id() + "/queue")
                            .header("Authorization", "Bearer " + nonCustomerJwt))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void adminQueueMonitoringReturnsSummaryCountsServiceFilteringAndPrivacySafeTokens() throws Exception {
        ServiceOffering serviceA = serviceRepository.save(
                new ServiceOffering("General Clinic", "Medical visits.", 20, true)
        );
        ServiceOffering serviceB = serviceRepository.save(
                new ServiceOffering("Banking Counter", "Account services.", 15, true)
        );
        LocalDate date1 = LocalDate.now().plusDays(1);
        LocalDate date2 = LocalDate.now().plusDays(2);

        // Date 1 - Service A (4 tokens): 001 COMPLETED, 002 SERVING, 003 WAITING, 004 CANCELLED
        AppointmentResponse a1 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(serviceA.getId(), date1, LocalTime.of(9, 0), "Visit A1"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse a2 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(serviceA.getId(), date1, LocalTime.of(9, 30), "Visit A2"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        appointmentService.bookAppointment(
                new CreateAppointmentRequest(serviceA.getId(), date1, LocalTime.of(10, 0), "Visit A3"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse a4 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(serviceA.getId(), date1, LocalTime.of(10, 30), "Visit A4"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));

        // Date 1 - Service B (2 tokens): b1 CALLED (independent counter on date1), b2 WAITING
        AppointmentResponse b1 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(serviceB.getId(), date1, LocalTime.of(9, 15), "Visit B1"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        appointmentService.bookAppointment(
                new CreateAppointmentRequest(serviceB.getId(), date1, LocalTime.of(9, 45), "Visit B2"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));

        // Date 2 - Service A (1 waiting token)
        appointmentService.bookAppointment(
                new CreateAppointmentRequest(serviceA.getId(), date2, LocalTime.of(9, 0), "Visit D2"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));

        confirmAppointmentAsStaff(a1.id());
        confirmAppointmentAsStaff(a2.id());
        confirmAppointmentAsStaff(b1.id());
        QueueToken t1 = queueTokenRepository.findByAppointmentId(a1.id()).orElseThrow();
        QueueToken t2 = queueTokenRepository.findByAppointmentId(a2.id()).orElseThrow();
        staffQueueService.callNextToken(serviceA.getId(), date1);
        staffQueueService.updateTokenStatus(t1.getId(), TokenStatus.SERVING);
        staffQueueService.updateTokenStatus(t1.getId(), TokenStatus.COMPLETED);

        staffQueueService.callNextToken(serviceA.getId(), date1);
        staffQueueService.updateTokenStatus(t2.getId(), TokenStatus.SERVING);

        staffQueueService.callNextToken(serviceB.getId(), date1); // Service B 001 -> CALLED independently on date1

        mockMvc.perform(patch("/api/appointments/" + a4.id() + "/cancel")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isOk());

        // 1. Summary across all services on date1
        mockMvc.perform(get("/api/admin/queue/summary")
                        .param("date", date1.toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalWaiting").value(2))
                .andExpect(jsonPath("$.totalCalled").value(1))
                .andExpect(jsonPath("$.totalServing").value(1))
                .andExpect(jsonPath("$.totalCompleted").value(1))
                .andExpect(jsonPath("$.totalCancelled").value(1))
                .andExpect(jsonPath("$.totalTokens").value(6))
                .andExpect(jsonPath("$.services.length()").value(2));

        // 2. Filtered summary for Service A on date1
        mockMvc.perform(get("/api/admin/queue/summary")
                        .param("date", date1.toString())
                        .param("serviceId", String.valueOf(serviceA.getId()))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceId").value(serviceA.getId()))
                .andExpect(jsonPath("$.totalWaiting").value(1))
                .andExpect(jsonPath("$.totalCalled").value(0))
                .andExpect(jsonPath("$.totalServing").value(1))
                .andExpect(jsonPath("$.totalCompleted").value(1))
                .andExpect(jsonPath("$.totalCancelled").value(1))
                .andExpect(jsonPath("$.services[0].serviceName").value("General Clinic"))
                .andExpect(jsonPath("$.services[0].currentServingTokenNumbers[0]").value("002"))
                .andExpect(jsonPath("$.services[0].waitingTokenNumbers[0]").value("003"));

        // 3. Detailed tokens filtered by Service A & date1 (privacy-safe: no customerId/purpose/email)
        mockMvc.perform(get("/api/admin/queue/tokens")
                        .param("date", date1.toString())
                        .param("serviceId", String.valueOf(serviceA.getId()))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].tokenNumber").value("001"))
                .andExpect(jsonPath("$[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$[0].serviceName").value("General Clinic"))
                .andExpect(jsonPath("$[0].customerId").doesNotExist())
                .andExpect(jsonPath("$[0].purpose").doesNotExist())
                .andExpect(jsonPath("$[1].tokenNumber").value("002"))
                .andExpect(jsonPath("$[1].status").value("SERVING"))
                .andExpect(jsonPath("$[2].tokenNumber").value("003"))
                .andExpect(jsonPath("$[2].status").value("WAITING"))
                .andExpect(jsonPath("$[3].tokenNumber").value("004"))
                .andExpect(jsonPath("$[3].status").value("CANCELLED"));

        // 4. Date2 filtering returns only date2's single WAITING token
        mockMvc.perform(get("/api/admin/queue/tokens")
                        .param("date", date2.toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].tokenNumber").value("001"))
                .andExpect(jsonPath("$[0].appointmentDate").value(date2.toString()));
    }

    @Test
    void adminQueueMonitoringRejectsCustomerStaffAndUnauthenticatedAccess() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Admin Security Service", "RBAC test.", 15, true)
        );
        String today = LocalDate.now().toString();

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/admin/queue/summary").param("date", today))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/queue/tokens").param("date", today))
                .andExpect(status().isUnauthorized());

        // CUSTOMER and STAFF -> 403
        for (String forbiddenJwt : List.of(customer1Token, staffToken)) {
            mockMvc.perform(get("/api/admin/queue/summary")
                            .param("date", today)
                            .param("serviceId", String.valueOf(service.getId()))
                            .header("Authorization", "Bearer " + forbiddenJwt))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/admin/queue/tokens")
                            .param("date", today)
                            .param("serviceId", String.valueOf(service.getId()))
                            .header("Authorization", "Bearer " + forbiddenJwt))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void adminAnalyticsCalculatesTotalsTokenStatusesServiceAndDailyBreakdown() throws Exception {
        ServiceOffering clinic = serviceRepository.save(
                new ServiceOffering("Analytics Clinic", "Medical visits.", 20, true)
        );
        ServiceOffering banking = serviceRepository.save(
                new ServiceOffering("Analytics Bank", "Account services.", 15, true)
        );
        LocalDate day1 = LocalDate.now().plusDays(1);
        LocalDate day2 = LocalDate.now().plusDays(2);
        LocalDate outOfRangeDay = LocalDate.now().plusDays(10);

        // Day 1 - Clinic: 4 appointments -> 001 COMPLETED, 002 SERVING+CONFIRMED, 003 CANCELLED, 004 WAITING+BOOKED
        AppointmentResponse c1 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(clinic.getId(), day1, LocalTime.of(9, 0), "Checkup 1"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse c2 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(clinic.getId(), day1, LocalTime.of(9, 30), "Checkup 2"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        AppointmentResponse c3 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(clinic.getId(), day1, LocalTime.of(10, 0), "Checkup 3"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        appointmentService.bookAppointment(
                new CreateAppointmentRequest(clinic.getId(), day1, LocalTime.of(10, 30), "Checkup 4"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));

        confirmAppointmentAsStaff(c1.id());
        confirmAppointmentAsStaff(c2.id());

        QueueToken t1 = queueTokenRepository.findByAppointmentId(c1.id()).orElseThrow();
        QueueToken t2 = queueTokenRepository.findByAppointmentId(c2.id()).orElseThrow();
        staffQueueService.callNextToken(clinic.getId(), day1);
        staffQueueService.updateTokenStatus(t1.getId(), TokenStatus.SERVING);
        staffQueueService.updateTokenStatus(t1.getId(), TokenStatus.COMPLETED); // syncs BOTH token and appointment c1 to COMPLETED

        staffQueueService.callNextToken(clinic.getId(), day1);
        staffQueueService.updateTokenStatus(t2.getId(), TokenStatus.SERVING); // c2 token SERVING, appt CONFIRMED

        mockMvc.perform(patch("/api/appointments/" + c3.id() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk()); // c3 appt & token CANCELLED

        // Day 2 - Banking: 1 CALLED + CONFIRMED appointment
        AppointmentResponse b1 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(banking.getId(), day2, LocalTime.of(11, 0), "Bank visit"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        confirmAppointmentAsStaff(b1.id());
        staffQueueService.callNextToken(banking.getId(), day2); // Banking 001 CALLED, appt CONFIRMED

        // Day 10 (outside day1..day2) -> must NOT be counted
        appointmentService.bookAppointment(
                new CreateAppointmentRequest(clinic.getId(), outOfRangeDay, LocalTime.of(11, 0), "Future visit"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));

        mockMvc.perform(get("/api/admin/analytics/reports")
                        .param("startDate", day1.toString())
                        .param("endDate", day2.toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value(day1.toString()))
                .andExpect(jsonPath("$.endDate").value(day2.toString()))
                .andExpect(jsonPath("$.summary.totalAppointments").value(5))
                .andExpect(jsonPath("$.summary.bookedAppointments").value(1))
                .andExpect(jsonPath("$.summary.confirmedAppointments").value(2))
                .andExpect(jsonPath("$.summary.completedAppointments").value(1))
                .andExpect(jsonPath("$.summary.cancelledAppointments").value(1))
                .andExpect(jsonPath("$.summary.totalTokens").value(5))
                .andExpect(jsonPath("$.tokenStats.waitingTokens").value(1))
                .andExpect(jsonPath("$.tokenStats.calledTokens").value(1))
                .andExpect(jsonPath("$.tokenStats.servingTokens").value(1))
                .andExpect(jsonPath("$.tokenStats.completedTokens").value(1))
                .andExpect(jsonPath("$.tokenStats.cancelledTokens").value(1))
                .andExpect(jsonPath("$.tokenStats.totalTokens").value(5))
                .andExpect(jsonPath("$.serviceStats.length()").value(2))
                .andExpect(jsonPath("$.serviceStats[0].serviceName").value("Analytics Clinic"))
                .andExpect(jsonPath("$.serviceStats[0].totalAppointments").value(4))
                .andExpect(jsonPath("$.serviceStats[0].completedAppointments").value(1))
                .andExpect(jsonPath("$.serviceStats[0].cancelledAppointments").value(1))
                .andExpect(jsonPath("$.serviceStats[0].totalTokens").value(4))
                .andExpect(jsonPath("$.serviceStats[1].serviceName").value("Analytics Bank"))
                .andExpect(jsonPath("$.serviceStats[1].totalAppointments").value(1))
                .andExpect(jsonPath("$.dailyStats.length()").value(2))
                .andExpect(jsonPath("$.dailyStats[0].date").value(day1.toString()))
                .andExpect(jsonPath("$.dailyStats[0].totalAppointments").value(4))
                .andExpect(jsonPath("$.dailyStats[1].date").value(day2.toString()))
                .andExpect(jsonPath("$.dailyStats[1].totalAppointments").value(1));
    }

    @Test
    void adminAnalyticsSupportsServiceFilterEmptyReportsAndValidationErrors() throws Exception {
        ServiceOffering clinic = serviceRepository.save(
                new ServiceOffering("Clinic Only", "Clinic visits.", 20, true)
        );
        ServiceOffering support = serviceRepository.save(
                new ServiceOffering("Support Only", "Help desk.", 15, true)
        );
        LocalDate day1 = LocalDate.now().plusDays(1);
        LocalDate emptyStart = LocalDate.now().plusDays(20);
        LocalDate emptyEnd = LocalDate.now().plusDays(22);

        appointmentService.bookAppointment(
                new CreateAppointmentRequest(clinic.getId(), day1, LocalTime.of(9, 0), "Clinic booking"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        appointmentService.bookAppointment(
                new CreateAppointmentRequest(support.getId(), day1, LocalTime.of(10, 0), "Support booking"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));

        // Filter by Clinic -> only 1 appointment/token reported consistently
        mockMvc.perform(get("/api/admin/analytics/reports")
                        .param("startDate", day1.toString())
                        .param("endDate", day1.toString())
                        .param("serviceId", String.valueOf(clinic.getId()))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceId").value(clinic.getId()))
                .andExpect(jsonPath("$.serviceName").value("Clinic Only"))
                .andExpect(jsonPath("$.summary.totalAppointments").value(1))
                .andExpect(jsonPath("$.summary.totalTokens").value(1))
                .andExpect(jsonPath("$.tokenStats.waitingTokens").value(1))
                .andExpect(jsonPath("$.serviceStats.length()").value(1))
                .andExpect(jsonPath("$.dailyStats.length()").value(1));

        // Empty date range -> zero metrics & empty dailyStats
        mockMvc.perform(get("/api/admin/analytics/reports")
                        .param("startDate", emptyStart.toString())
                        .param("endDate", emptyEnd.toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalAppointments").value(0))
                .andExpect(jsonPath("$.summary.totalTokens").value(0))
                .andExpect(jsonPath("$.dailyStats.length()").value(0));

        // Invalid date range (startDate > endDate) -> 400
        mockMvc.perform(get("/api/admin/analytics/reports")
                        .param("startDate", day1.plusDays(3).toString())
                        .param("endDate", day1.toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        // Non-existent serviceId -> 404
        mockMvc.perform(get("/api/admin/analytics/reports")
                        .param("startDate", day1.toString())
                        .param("endDate", day1.toString())
                        .param("serviceId", "999999")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void adminAnalyticsRejectsCustomerStaffAndUnauthenticatedAccess() throws Exception {
        mockMvc.perform(get("/api/admin/analytics/reports"))
                .andExpect(status().isUnauthorized());

        for (String forbiddenJwt : List.of(customer1Token, staffToken)) {
            mockMvc.perform(get("/api/admin/analytics/reports")
                            .header("Authorization", "Bearer " + forbiddenJwt))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void customerNotificationsCreatedOnTokenCalledServingCompletedAndCancelled() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Notification Clinic", "Consultation visits.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse a1 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Checkup 1"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse a2 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "Checkup 2"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 0), "Customer 2 visit"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));

        // Booking alone creates zero notifications
        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        QueueToken t1 = queueTokenRepository.findByAppointmentId(a1.id()).orElseThrow();
        confirmAppointmentAsStaff(a1.id());

        // 1. Call Next Token (001) -> TOKEN_CALLED notification for customer1
        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        // 2. Start Serving (001) -> TOKEN_SERVING notification
        mockMvc.perform(patch("/api/staff/queue/tokens/" + t1.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.SERVING))))
                .andExpect(status().isOk());

        // 3. Complete Token -> automatically marks appointment a1 COMPLETED and generates 1 APPOINTMENT_COMPLETED notification
        mockMvc.perform(patch("/api/staff/queue/tokens/" + t1.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.COMPLETED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.appointmentStatus").value("COMPLETED"));

        // Re-invoking notifyAppointmentCompleted must remain idempotent (no duplicate notification)
        Appointment completedA1 = appointmentRepository.findWithServiceById(a1.id()).orElseThrow();
        assertThat(completedA1.getStatus()).isEqualTo(AppointmentStatus.COMPLETED);
        assertThat(notificationRepository.findByCustomerIdOrderByCreatedAtDescIdDesc(101L))
                .filteredOn(n -> n.getAppointmentId().equals(a1.id())
                        && n.getType() == NotificationType.APPOINTMENT_COMPLETED)
                .hasSize(1);

        // 4. Customer cancels a2 -> APPOINTMENT_CANCELLED notification
        mockMvc.perform(patch("/api/appointments/" + a2.id() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk());

        // customer1 has 4 notifications (CALLED, SERVING, COMPLETED, CANCELLED); customer2 still has 0
        MvcResult listRes = mockMvc.perform(get("/api/notifications/my")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andReturn();

        mockMvc.perform(get("/api/notifications/my")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        JsonNode items = objectMapper.readTree(listRes.getResponse().getContentAsString());
        Long firstNotifId = items.get(0).get("id").asLong();

        // Mark one notification read -> unreadCount drops from 4 to 3 and unreadOnly filter shows 3
        mockMvc.perform(patch("/api/notifications/" + firstNotifId + "/read")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isRead").value(true))
                .andExpect(jsonPath("$.readAt").isNotEmpty());

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(3));

        mockMvc.perform(get("/api/notifications/my")
                        .param("unreadOnly", "true")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));

        // Mark all as read -> updatedCount = 3, unreadCount = 0
        mockMvc.perform(patch("/api/notifications/read-all")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(3));

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
    }

    @Test
    void concurrentStatusUpdatePreventsDuplicateNotifications() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Concurrency Notify", "Concurrent cancellation test.", 15, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse booked = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(11, 0), "Concurrent check"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> outcomes = new ArrayList<>();

        for (int i = 0; i < 2; i++) {
            outcomes.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    appointmentService.cancelAppointment(
                            booked.id(),
                            new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER")
                    );
                    return true;
                } catch (Exception ex) {
                    return false;
                }
            }));
        }

        ready.await();
        start.countDown();

        int successes = 0;
        for (Future<Boolean> f : outcomes) {
            if (Boolean.TRUE.equals(f.get())) {
                successes++;
            }
        }
        executor.shutdown();

        assertThat(successes).isEqualTo(1);
        List<CustomerNotification> saved = notificationRepository.findByCustomerIdOrderByCreatedAtDescIdDesc(101L);
        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getType()).isEqualTo(NotificationType.APPOINTMENT_CANCELLED);
    }

    @Test
    void customerNotificationsEnforceOwnershipAndCustomerOnlyAccess() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("RBAC Notify", "Security check.", 15, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse booked = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 0), "Cancel notify"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));

        mockMvc.perform(patch("/api/appointments/" + booked.id() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk());

        Long customer1NotificationId = notificationRepository
                .findByCustomerIdOrderByCreatedAtDescIdDesc(101L)
                .get(0)
                .getId();

        // Another customer cannot mark customer1's notification read -> 403
        mockMvc.perform(patch("/api/notifications/" + customer1NotificationId + "/read")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isForbidden());

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/notifications/my")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications/unread-count")).andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/notifications/" + customer1NotificationId + "/read"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/notifications/read-all")).andExpect(status().isUnauthorized());

        // STAFF and ADMIN -> 403
        for (String forbiddenJwt : List.of(staffToken, adminToken)) {
            mockMvc.perform(get("/api/notifications/my")
                            .header("Authorization", "Bearer " + forbiddenJwt))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/notifications/unread-count")
                            .header("Authorization", "Bearer " + forbiddenJwt))
                    .andExpect(status().isForbidden());
            mockMvc.perform(patch("/api/notifications/" + customer1NotificationId + "/read")
                            .header("Authorization", "Bearer " + forbiddenJwt))
                    .andExpect(status().isForbidden());
            mockMvc.perform(patch("/api/notifications/read-all")
                            .header("Authorization", "Bearer " + forbiddenJwt))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void jwtValidationRejectsTamperedMalformedMissingUserIdInvalidRoleAndExpiredTokens() throws Exception {
        String wrongKeyToken = Jwts.builder()
                .subject("customer1@example.com")
                .claim("userId", 101L)
                .claim("email", "customer1@example.com")
                .claim("role", "CUSTOMER")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600_000L))
                .signWith(Keys.hmacShaKeyFor("another-completely-different-32-byte-secret-key".getBytes(StandardCharsets.UTF_8)))
                .compact();

        String missingUserIdToken = Jwts.builder()
                .subject("customer1@example.com")
                .claim("email", "customer1@example.com")
                .claim("role", "CUSTOMER")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600_000L))
                .signWith(Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8)))
                .compact();

        String invalidRoleToken = createJwt(101L, "customer1@example.com", "SUPERUSER", 3600_000L);
        String expiredCustomerToken = createJwt(101L, "customer1@example.com", "CUSTOMER", -10_000L);
        String expiredStaffToken = createJwt(201L, "staff@example.com", "STAFF", -10_000L);
        String expiredAdminToken = createJwt(301L, "admin@example.com", "ADMIN", -10_000L);

        // Tampered, wrong-key, malformed, missing userId, invalid role -> 401
        String tamperedToken = customer1Token.substring(0, customer1Token.length() - 2) + "XX";
        for (String badToken : List.of(tamperedToken, wrongKeyToken, "not.a.jwt", missingUserIdToken, invalidRoleToken)) {
            mockMvc.perform(get("/api/appointments/my")
                            .header("Authorization", "Bearer " + badToken))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(get("/api/notifications/my")
                            .header("Authorization", "Bearer " + badToken))
                    .andExpect(status().isUnauthorized());
        }

        // Expired tokens rejected on newer endpoints too -> 401
        mockMvc.perform(get("/api/appointments/my/queue")
                        .header("Authorization", "Bearer " + expiredCustomerToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", "Bearer " + expiredCustomerToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/staff/queue/serving")
                        .header("Authorization", "Bearer " + expiredStaffToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/queue/summary")
                        .header("Authorization", "Bearer " + expiredAdminToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/analytics/reports")
                        .header("Authorization", "Bearer " + expiredAdminToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void concurrentStaffQueueTokenUpdatesAllowOnlyOneValidTransition() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Concurrent Serving", "Same token race test.", 15, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse booked = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Race test"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        QueueToken token = queueTokenRepository.findByAppointmentId(booked.id()).orElseThrow();
        confirmAppointmentAsStaff(booked.id());

        staffQueueService.callNextToken(service.getId(), targetDate);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();

        for (int i = 0; i < 2; i++) {
            results.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    staffQueueService.updateTokenStatus(token.getId(), TokenStatus.SERVING);
                    return true;
                } catch (Exception ex) {
                    return false;
                }
            }));
        }

        ready.await();
        start.countDown();

        int succeeded = 0;
        for (Future<Boolean> f : results) {
            if (Boolean.TRUE.equals(f.get())) {
                succeeded++;
            }
        }
        executor.shutdown();

        assertThat(succeeded).isEqualTo(1);
        QueueToken updatedToken = queueTokenRepository.findById(token.getId()).orElseThrow();
        assertThat(updatedToken.getStatus()).isEqualTo(TokenStatus.SERVING);
        assertThat(notificationRepository.findByCustomerIdOrderByCreatedAtDescIdDesc(101L))
                .filteredOn(n -> n.getType() == NotificationType.TOKEN_SERVING)
                .hasSize(1);
    }

    @Test
    void cancellingAppointmentWithCompletedTokenIsRejectedAndPreservesCompletedToken() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Completed Guard Desk", "Terminal token check.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse completedFlow = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Completed token check"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse activeFlow = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "Active token check"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));

        QueueToken t1 = queueTokenRepository.findByAppointmentId(completedFlow.id()).orElseThrow();
        confirmAppointmentAsStaff(completedFlow.id());
        staffQueueService.callNextToken(service.getId(), targetDate);
        staffQueueService.updateTokenStatus(t1.getId(), TokenStatus.SERVING);
        staffQueueService.updateTokenStatus(t1.getId(), TokenStatus.COMPLETED);

        // Bug 1 Regression: Customer cannot cancel an appointment after STAFF completes its queue token (HTTP 400)
        mockMvc.perform(patch("/api/appointments/" + completedFlow.id() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Completed appointments cannot be cancelled"));

        // Staff cannot cancel an appointment whose token & status are COMPLETED (HTTP 400)
        mockMvc.perform(patch("/api/staff/appointments/" + completedFlow.id() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateAppointmentStatusRequest(AppointmentStatus.CANCELLED))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Completed appointments cannot be modified"));

        // Verify both appointment and token remain COMPLETED and no cancellation notification exists
        Appointment persistedAppt = appointmentRepository.findById(completedFlow.id()).orElseThrow();
        assertThat(persistedAppt.getStatus()).isEqualTo(AppointmentStatus.COMPLETED);
        QueueToken preserved = queueTokenRepository.findById(t1.getId()).orElseThrow();
        assertThat(preserved.getStatus()).isEqualTo(TokenStatus.COMPLETED);
        assertThat(notificationRepository.existsByAppointmentIdAndType(
                completedFlow.id(), NotificationType.APPOINTMENT_CANCELLED)).isFalse();

        // Defense-in-depth: even if a legacy DB row had a COMPLETED token while appointment was still BOOKED, cancellation is still blocked
        Appointment mismatched = saveAppointment(101L, service, targetDate, LocalTime.of(10, 0), AppointmentStatus.BOOKED);
        QueueToken completedLegacyToken = new QueueToken();
        completedLegacyToken.setAppointment(mismatched);
        completedLegacyToken.setService(service);
        completedLegacyToken.setAppointmentDate(targetDate);
        completedLegacyToken.setSequenceNumber(99);
        completedLegacyToken.setTokenNumber("099");
        completedLegacyToken.setStatus(TokenStatus.COMPLETED);
        queueTokenRepository.save(completedLegacyToken);

        mockMvc.perform(patch("/api/appointments/" + mismatched.getId() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Appointments with a completed queue token cannot be cancelled"));
        assertThat(queueTokenRepository.findById(completedLegacyToken.getId()).orElseThrow().getStatus())
                .isEqualTo(TokenStatus.COMPLETED);

        // Active WAITING appointment still cancels cleanly
        mockMvc.perform(patch("/api/appointments/" + activeFlow.id() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.tokenStatus").value("CANCELLED"));
    }

    @Test
    void completedAppointmentAppearsInCustomerCompletedFilterAndExcludesOtherStatuses() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Completed Filter Clinic", "Filter regression check.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse completedBooking = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Completed visit"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse bookedOnly = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "Booked visit"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse cancelledBooking = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 0), "Cancelled visit"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));

        // Staff confirms and completes the first appointment via the live queue endpoint
        QueueToken completedToken = queueTokenRepository.findByAppointmentId(completedBooking.id()).orElseThrow();
        confirmAppointmentAsStaff(completedBooking.id());
        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/staff/queue/tokens/" + completedToken.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.SERVING))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/staff/queue/tokens/" + completedToken.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.COMPLETED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.appointmentStatus").value("COMPLETED"));

        // Customer cancels the third appointment
        mockMvc.perform(patch("/api/appointments/" + cancelledBooking.id() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk());

        // COMPLETED filter returns ONLY the completed appointment
        mockMvc.perform(get("/api/appointments/my")
                        .param("status", "COMPLETED")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(completedBooking.id()))
                .andExpect(jsonPath("$[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$[0].tokenStatus").value("COMPLETED"));

        // BOOKED filter returns ONLY the booked appointment
        mockMvc.perform(get("/api/appointments/my")
                        .param("status", "BOOKED")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(bookedOnly.id()));

        // CANCELLED filter returns ONLY the cancelled appointment
        mockMvc.perform(get("/api/appointments/my")
                        .param("status", "CANCELLED")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(cancelledBooking.id()));

        // Unfiltered ALL listing includes all 3 appointments
        mockMvc.perform(get("/api/appointments/my")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void staffAndAdminAppointmentListingSupportsCombinedDateStatusAndServiceFilters() throws Exception {
        ServiceOffering clinic = serviceRepository.save(
                new ServiceOffering("Filter Clinic", "Clinic visits.", 20, true)
        );
        ServiceOffering support = serviceRepository.save(
                new ServiceOffering("Filter Support", "Support visits.", 15, true)
        );
        LocalDate d1 = LocalDate.now().plusDays(1);
        LocalDate d2 = LocalDate.now().plusDays(2);

        AppointmentResponse match = appointmentService.bookAppointment(
                new CreateAppointmentRequest(clinic.getId(), d1, LocalTime.of(9, 0), "Target match"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        appointmentService.bookAppointment(
                new CreateAppointmentRequest(clinic.getId(), d1, LocalTime.of(9, 30), "Wrong status"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        AppointmentResponse wrongService = appointmentService.bookAppointment(
                new CreateAppointmentRequest(support.getId(), d1, LocalTime.of(10, 0), "Wrong service"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse wrongDate = appointmentService.bookAppointment(
                new CreateAppointmentRequest(clinic.getId(), d2, LocalTime.of(10, 30), "Wrong date"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));

        // Confirm match, wrongService, and wrongDate so only 'match' satisfies (d1 + CONFIRMED + clinic)
        for (Long id : List.of(match.id(), wrongService.id(), wrongDate.id())) {
            mockMvc.perform(patch("/api/staff/appointments/" + id + "/status")
                            .header("Authorization", "Bearer " + staffToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED))))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/api/staff/appointments")
                        .param("date", d1.toString())
                        .param("status", "CONFIRMED")
                        .param("serviceId", String.valueOf(clinic.getId()))
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(match.id()));

        mockMvc.perform(get("/api/admin/appointments")
                        .param("date", d1.toString())
                        .param("status", "CONFIRMED")
                        .param("serviceId", String.valueOf(clinic.getId()))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(match.id()));
    }

    @Test
    void callNextRejectsWhenOnlyBookedAppointmentsExistAndBookedTokenCannotBeCalled() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Confirmation Gate Desk", "Requires staff confirmation.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse first = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Checkup A"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse second = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "Checkup B"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));

        // Neither appointment is CONFIRMED -> Call Next must fail clearly and leave tokens WAITING
        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "No confirmed waiting appointments are available in the queue for this service and date"));

        mockMvc.perform(get("/api/staff/queue")
                        .param("serviceId", String.valueOf(service.getId()))
                        .param("date", targetDate.toString())
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.waiting.length()").value(0))
                .andExpect(jsonPath("$.pendingConfirmation.length()").value(2))
                .andExpect(jsonPath("$.pendingConfirmation[0].tokenNumber").value("001"))
                .andExpect(jsonPath("$.pendingConfirmation[1].tokenNumber").value("002"));

        assertThat(queueTokenRepository.findByAppointmentId(first.id()).orElseThrow().getStatus())
                .isEqualTo(TokenStatus.WAITING);
        assertThat(queueTokenRepository.findByAppointmentId(second.id()).orElseThrow().getStatus())
                .isEqualTo(TokenStatus.WAITING);
    }

    @Test
    void callNextSkipsBookedAppointmentsAndSelectsConfirmedTokenThenCallsBookedAfterConfirmation() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Priority Gate Desk", "Skips unconfirmed tokens.", 15, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse unconfirmedFirst = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Unconfirmed 001"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse confirmedSecond = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "Confirmed 002"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        AppointmentResponse cancelledThird = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 0), "Cancelled 003"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));

        // Confirm only #002; cancel #003; leave #001 BOOKED
        confirmAppointmentAsStaff(confirmedSecond.id());
        mockMvc.perform(patch("/api/appointments/" + cancelledThird.id() + "/cancel")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk());

        // Call Next skips BOOKED #001 and calls CONFIRMED #002
        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("002"))
                .andExpect(jsonPath("$.appointmentStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.status").value("CALLED"));

        // Complete #002 so the counter is free again; #001 (BOOKED) and #003 (CANCELLED) are still ineligible -> 400
        QueueToken token2 = queueTokenRepository.findByAppointmentId(confirmedSecond.id()).orElseThrow();
        staffQueueService.updateTokenStatus(token2.getId(), TokenStatus.SERVING);
        staffQueueService.updateTokenStatus(token2.getId(), TokenStatus.COMPLETED);

        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "No confirmed waiting appointments are available in the queue for this service and date"));

        // Now STAFF confirms #001 via API -> token moves into eligible waiting list and Call Next selects #001
        mockMvc.perform(patch("/api/staff/appointments/" + unconfirmedFirst.id() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.tokenStatus").value("WAITING"));

        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andExpect(jsonPath("$.status").value("CALLED"));
    }

    @Test
    void customerCannotConfirmAppointmentAndCancelledOrCompletedAppointmentsCannotBeCalled() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Authorization Gate Desk", "Role and terminal state rules.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse activeBooking = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Active check"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse cancelledBooking = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "Cancelled check"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));

        // CUSTOMER must receive 403 when attempting to confirm an appointment
        mockMvc.perform(patch("/api/staff/appointments/" + activeBooking.id() + "/status")
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED))))
                .andExpect(status().isForbidden());

        // Cancel #002
        mockMvc.perform(patch("/api/appointments/" + cancelledBooking.id() + "/cancel")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isOk());

        // STAFF confirms #001, calls -> serves -> completes #001
        confirmAppointmentAsStaff(activeBooking.id());
        MvcResult called = mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andReturn();
        Long token1Id = objectMapper.readTree(called.getResponse().getContentAsString()).get("id").asLong();

        staffQueueService.updateTokenStatus(token1Id, TokenStatus.SERVING);
        staffQueueService.updateTokenStatus(token1Id, TokenStatus.COMPLETED);

        // With #001 COMPLETED and #002 CANCELLED, Call Next cannot call either appointment
        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "No confirmed waiting appointments are available in the queue for this service and date"));
    }

    @Test
    void singleCounterPreventsSecondCallWhileCalledOrServingAndBlocksDirectBypass() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Single Counter Clinic", "One token active at a time.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse a1 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Patient 1"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse a2 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "Patient 2"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        confirmAppointmentAsStaff(a1.id());
        confirmAppointmentAsStaff(a2.id());

        QueueToken t1 = queueTokenRepository.findByAppointmentId(a1.id()).orElseThrow();
        QueueToken t2 = queueTokenRepository.findByAppointmentId(a2.id()).orElseThrow();

        // Test A: First Call Next succeeds (001 -> CALLED); second Call Next returns 409 Conflict
        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andExpect(jsonPath("$.status").value("CALLED"));

        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "Another customer is already being served or has been called for this service and date."));

        // Test B: Transition 001 to SERVING; Call Next still returns 409 Conflict and direct status update cannot bypass
        mockMvc.perform(patch("/api/staff/queue/tokens/" + t1.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.SERVING))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SERVING"));

        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isConflict());

        for (TokenStatus bypassTarget : List.of(TokenStatus.CALLED, TokenStatus.SERVING)) {
            mockMvc.perform(patch("/api/staff/queue/tokens/" + t2.getId() + "/status")
                            .header("Authorization", "Bearer " + staffToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(bypassTarget))))
                    .andExpect(status().isBadRequest());
        }

        // Token 002 remains WAITING with zero TOKEN_CALLED notifications
        assertThat(queueTokenRepository.findById(t2.getId()).orElseThrow().getStatus())
                .isEqualTo(TokenStatus.WAITING);
        assertThat(notificationRepository.existsByAppointmentIdAndType(a2.id(), NotificationType.TOKEN_CALLED))
                .isFalse();

        // Test C: Completing 001 frees the counter so 002 can be called
        mockMvc.perform(patch("/api/staff/queue/tokens/" + t1.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.COMPLETED))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("002"))
                .andExpect(jsonPath("$.status").value("CALLED"));
    }

    @Test
    void singleCounterAllowsNextTokenAfterCalledTokenCancelledAndKeepsServicesAndDatesIndependent() throws Exception {
        ServiceOffering serviceA = serviceRepository.save(
                new ServiceOffering("Service A Counter", "First independent counter.", 15, true)
        );
        ServiceOffering serviceB = serviceRepository.save(
                new ServiceOffering("Service B Counter", "Second independent counter.", 15, true)
        );
        LocalDate date1 = LocalDate.now().plusDays(1);
        LocalDate date2 = LocalDate.now().plusDays(2);

        AppointmentResponse a1 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(serviceA.getId(), date1, LocalTime.of(9, 0), "A1"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse a2 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(serviceA.getId(), date1, LocalTime.of(9, 30), "A2"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        AppointmentResponse b1 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(serviceB.getId(), date1, LocalTime.of(9, 0), "B1"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse aDate2 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(serviceA.getId(), date2, LocalTime.of(9, 0), "A Date2"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));

        confirmAppointmentAsStaff(a1.id());
        confirmAppointmentAsStaff(a2.id());
        confirmAppointmentAsStaff(b1.id());
        confirmAppointmentAsStaff(aDate2.id());

        QueueToken tA1 = queueTokenRepository.findByAppointmentId(a1.id()).orElseThrow();

        // Call A1 on (serviceA, date1) -> Service A/date1 is now busy
        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(serviceA.getId(), date1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("001"));

        // Test E: Different service on the same date (serviceB, date1) is NOT blocked
        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(serviceB.getId(), date1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andExpect(jsonPath("$.serviceId").value(serviceB.getId()));

        // Test F: Same service on a different date (serviceA, date2) is NOT blocked
        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(serviceA.getId(), date2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andExpect(jsonPath("$.appointmentDate").value(date2.toString()));

        // Test D: Cancelling CALLED token tA1 frees (serviceA, date1) so A2 (002) can be called
        mockMvc.perform(patch("/api/staff/queue/tokens/" + tA1.getId() + "/status")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTokenStatusRequest(TokenStatus.CANCELLED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(serviceA.getId(), date1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("002"))
                .andExpect(jsonPath("$.status").value("CALLED"));
    }

    @Test
    void callNextInitializesMissingQueueCounterAndProgressesCleanlyOnPreExistingAppointments() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("Migration Counter", "Pre-existing bookings without queue_counters row.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse first = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Pre-existing 1"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse second = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "Pre-existing 2"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        confirmAppointmentAsStaff(first.id());
        confirmAppointmentAsStaff(second.id());

        // Guarantee no queue_counters row exists before the first Call Next request
        queueCounterRepository.deleteAll();
        assertThat(queueCounterRepository.existsByServiceIdAndAppointmentDate(service.getId(), targetDate)).isFalse();

        mockMvc.perform(post("/api/staff/queue/call-next")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CallNextTokenRequest(service.getId(), targetDate))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenNumber").value("001"))
                .andExpect(jsonPath("$.status").value("CALLED"));

        assertThat(queueCounterRepository.existsByServiceIdAndAppointmentDate(service.getId(), targetDate)).isTrue();
    }

    @Test
    void estimatedWaitingTimeHandlesBookedConfirmedIdleAndInsufficientHistorySafely() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("EWT General Desk", "Configured 20m fallback test.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);
        LocalDate pastDate = LocalDate.now().minusDays(1);

        // Seed only 2 historical samples (< minHistoricalSamples=3) -> must safely fall back to 20 min
        for (int i = 0; i < 2; i++) {
            Appointment histAppt = saveAppointment(102L, service, pastDate, LocalTime.of(9 + i, 0), AppointmentStatus.COMPLETED);
            QueueToken histToken = new QueueToken();
            histToken.setAppointment(histAppt);
            histToken.setService(service);
            histToken.setAppointmentDate(pastDate);
            histToken.setSequenceNumber(i + 1);
            histToken.setTokenNumber(String.format("%03d", i + 1));
            histToken.setStatus(TokenStatus.COMPLETED);
            histToken.setServingStartedAt(LocalDateTime.now().minusDays(1).minusMinutes(5));
            histToken.setCompletedAt(LocalDateTime.now().minusDays(1));
            queueTokenRepository.save(histToken);
        }

        // Book #001 (left BOOKED) and #002, #003, #004 (CONFIRMED)
        AppointmentResponse booked1 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Booked 1"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse confirmed2 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "Confirmed 2"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        AppointmentResponse confirmed3 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 0), "Confirmed 3"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse confirmed4 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 30), "Confirmed 4"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));

        confirmAppointmentAsStaff(confirmed2.id());
        confirmAppointmentAsStaff(confirmed3.id());
        confirmAppointmentAsStaff(confirmed4.id());

        // BOOKED appointment #001 must NOT receive a misleading numeric estimate
        mockMvc.perform(get("/api/appointments/" + booked1.id() + "/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estimationAvailable").value(false))
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(nullValue()))
                .andExpect(jsonPath("$.estimatedWaitingText").value("Awaiting staff confirmation"))
                .andExpect(jsonPath("$.currentCounterStatus").value("IDLE"));

        // #002 is first CONFIRMED token -> 0 confirmed ahead -> 0 min (Counter IDLE)
        mockMvc.perform(get("/api/appointments/" + confirmed2.id() + "/queue")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estimationAvailable").value(true))
                .andExpect(jsonPath("$.confirmedWaitingAhead").value(0))
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(0))
                .andExpect(jsonPath("$.averageServiceDurationMinutes").value(20))
                .andExpect(jsonPath("$.currentCounterStatus").value("IDLE"));

        // #003 sees 1 CONFIRMED token ahead (#002; unconfirmed #001 ignored) -> 20 min
        mockMvc.perform(get("/api/appointments/" + confirmed3.id() + "/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedWaitingAhead").value(1))
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(20))
                .andExpect(jsonPath("$.estimatedWaitingText").value("Approximately 20 minutes"));

        // #004 sees 2 CONFIRMED tokens ahead (#002, #003) -> 40 min
        mockMvc.perform(get("/api/appointments/" + confirmed4.id() + "/queue")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedWaitingAhead").value(2))
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(40))
                .andExpect(jsonPath("$.estimatedWaitingText").value("Approximately 40 minutes"));

        // Confirm #001 -> now #003 has 2 confirmed ahead (#001, #002) -> 40 min
        confirmAppointmentAsStaff(booked1.id());
        mockMvc.perform(get("/api/appointments/" + confirmed3.id() + "/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedWaitingAhead").value(2))
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(40));
    }

    @Test
    void estimatedWaitingTimeAccountsForCalledServingElapsedInvalidTimestampsCompletionAndCancellation() throws Exception {
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("EWT Counter Flow", "Called & serving timing.", 20, true)
        );
        LocalDate targetDate = LocalDate.now().plusDays(1);

        AppointmentResponse a1 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Visit 1"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        AppointmentResponse a2 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "Visit 2"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        AppointmentResponse a3 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(10, 0), "Visit 3"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        confirmAppointmentAsStaff(a1.id());
        confirmAppointmentAsStaff(a2.id());
        confirmAppointmentAsStaff(a3.id());

        // Call #001 -> token.calledAt set, counter status = CALLED
        staffQueueService.callNextToken(service.getId(), targetDate);
        QueueToken t1 = queueTokenRepository.findByAppointmentId(a1.id()).orElseThrow();
        assertThat(t1.getCalledAt()).isNotNull();

        // #001 sees Proceed to counter (0 min); #002 sees CALLED counter + 0 waiting ahead = 20 min; #003 sees 20 + 20 = 40 min
        mockMvc.perform(get("/api/appointments/" + a1.id() + "/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(0))
                .andExpect(jsonPath("$.estimatedWaitingText").value("Proceed to counter"))
                .andExpect(jsonPath("$.currentCounterStatus").value("CALLED"));

        mockMvc.perform(get("/api/appointments/" + a2.id() + "/queue")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentCounterStatus").value("CALLED"))
                .andExpect(jsonPath("$.confirmedWaitingAhead").value(0))
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(20));

        mockMvc.perform(get("/api/appointments/" + a3.id() + "/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentCounterStatus").value("CALLED"))
                .andExpect(jsonPath("$.confirmedWaitingAhead").value(1))
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(40));

        // Transition #001 -> SERVING (sets servingStartedAt); backdate servingStartedAt by 8 minutes -> 12 min remaining
        staffQueueService.updateTokenStatus(t1.getId(), TokenStatus.SERVING);
        t1 = queueTokenRepository.findById(t1.getId()).orElseThrow();
        assertThat(t1.getServingStartedAt()).isNotNull();
        t1.setServingStartedAt(LocalDateTime.now().minusMinutes(8));
        queueTokenRepository.saveAndFlush(t1);

        mockMvc.perform(get("/api/appointments/" + a2.id() + "/queue")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentCounterStatus").value("SERVING"))
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(12))
                .andExpect(jsonPath("$.estimatedWaitingText").value("Approximately 12 minutes"));

        mockMvc.perform(get("/api/appointments/" + a3.id() + "/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(32));

        // Overdue serving (30m elapsed > 20m avg) clamps remaining time safely to 0 (never negative)
        t1.setServingStartedAt(LocalDateTime.now().minusMinutes(30));
        queueTokenRepository.saveAndFlush(t1);
        mockMvc.perform(get("/api/appointments/" + a2.id() + "/queue")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(0));

        // Invalid future timestamp falls back safely to full configured service time (20m)
        t1.setServingStartedAt(LocalDateTime.now().plusMinutes(10));
        queueTokenRepository.saveAndFlush(t1);
        mockMvc.perform(get("/api/appointments/" + a2.id() + "/queue")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(20));

        // Reset #001 startedAt cleanly, complete #001 (sets completedAt) and cancel #002 -> #003 drops to 0 min & IDLE
        t1.setServingStartedAt(LocalDateTime.now().minusMinutes(5));
        queueTokenRepository.saveAndFlush(t1);
        staffQueueService.updateTokenStatus(t1.getId(), TokenStatus.COMPLETED);
        assertThat(queueTokenRepository.findById(t1.getId()).orElseThrow().getCompletedAt()).isNotNull();

        mockMvc.perform(patch("/api/appointments/" + a2.id() + "/cancel")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/appointments/" + a3.id() + "/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentCounterStatus").value("IDLE"))
                .andExpect(jsonPath("$.confirmedWaitingAhead").value(0))
                .andExpect(jsonPath("$.estimatedWaitingMinutes").value(0));

        // Completed and cancelled appointments expose safe terminal messages
        mockMvc.perform(get("/api/appointments/" + a1.id() + "/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estimationAvailable").value(false))
                .andExpect(jsonPath("$.estimatedWaitingText").value("Completed"));

        mockMvc.perform(get("/api/appointments/" + a2.id() + "/queue")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estimationAvailable").value(false))
                .andExpect(jsonPath("$.estimatedWaitingText").value("Cancelled"));
    }

    @Test
    void estimatedWaitingTimeUsesValidHistoricalAverageExcludesCancelledAndProtectsCustomerPrivacy() throws Exception {
        // Configured duration is 30 min, but 3 historical completions (10, 12, 14 min) average 12 min
        ServiceOffering service = serviceRepository.save(
                new ServiceOffering("EWT History Desk", "Historical pace test.", 30, true)
        );
        LocalDate pastDate = LocalDate.now().minusDays(2);
        LocalDate targetDate = LocalDate.now().plusDays(1);

        int seq = 1;
        for (int durationMin : List.of(10, 12, 14)) {
            Appointment hist = saveAppointment(102L, service, pastDate, LocalTime.of(8 + seq, 0), AppointmentStatus.COMPLETED);
            QueueToken token = new QueueToken();
            token.setAppointment(hist);
            token.setService(service);
            token.setAppointmentDate(pastDate);
            token.setSequenceNumber(seq);
            token.setTokenNumber(String.format("%03d", seq));
            token.setStatus(TokenStatus.COMPLETED);
            LocalDateTime completedAt = LocalDateTime.now().minusDays(2);
            token.setServingStartedAt(completedAt.minusMinutes(durationMin));
            token.setCompletedAt(completedAt);
            queueTokenRepository.save(token);
            seq++;
        }

        // Cancelled token (60m) and corrupt completed token (completedAt < servingStartedAt) must be excluded from average
        Appointment cancelledHist = saveAppointment(102L, service, pastDate, LocalTime.of(14, 0), AppointmentStatus.CANCELLED);
        QueueToken cancelledHistToken = new QueueToken();
        cancelledHistToken.setAppointment(cancelledHist);
        cancelledHistToken.setService(service);
        cancelledHistToken.setAppointmentDate(pastDate);
        cancelledHistToken.setSequenceNumber(seq);
        cancelledHistToken.setTokenNumber(String.format("%03d", seq));
        cancelledHistToken.setStatus(TokenStatus.CANCELLED);
        cancelledHistToken.setServingStartedAt(LocalDateTime.now().minusDays(2).minusMinutes(60));
        cancelledHistToken.setCompletedAt(LocalDateTime.now().minusDays(2));
        queueTokenRepository.save(cancelledHistToken);
        seq++;

        Appointment invalidHist = saveAppointment(102L, service, pastDate, LocalTime.of(15, 0), AppointmentStatus.COMPLETED);
        QueueToken invalidHistToken = new QueueToken();
        invalidHistToken.setAppointment(invalidHist);
        invalidHistToken.setService(service);
        invalidHistToken.setAppointmentDate(pastDate);
        invalidHistToken.setSequenceNumber(seq);
        invalidHistToken.setTokenNumber(String.format("%03d", seq));
        invalidHistToken.setStatus(TokenStatus.COMPLETED);
        invalidHistToken.setServingStartedAt(LocalDateTime.now().minusDays(1));
        invalidHistToken.setCompletedAt(LocalDateTime.now().minusDays(2)); // corrupt: before servingStartedAt
        queueTokenRepository.save(invalidHistToken);

        AppointmentResponse c1 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 0), "Customer 2 booking"),
                new AuthenticatedUser(102L, "customer2@example.com", "CUSTOMER"));
        AppointmentResponse c2 = appointmentService.bookAppointment(
                new CreateAppointmentRequest(service.getId(), targetDate, LocalTime.of(9, 30), "Customer 1 booking"),
                new AuthenticatedUser(101L, "customer1@example.com", "CUSTOMER"));
        confirmAppointmentAsStaff(c1.id());
        confirmAppointmentAsStaff(c2.id());

        // Customer 1 sees historical avg = 12 min, 1 confirmed ahead -> 12 min (no other customer PII exposed)
        mockMvc.perform(get("/api/appointments/my/queue")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].averageServiceDurationMinutes").value(12))
                .andExpect(jsonPath("$[0].confirmedWaitingAhead").value(1))
                .andExpect(jsonPath("$[0].estimatedWaitingMinutes").value(12))
                .andExpect(jsonPath("$[0].estimatedWaitingText").value("Approximately 12 minutes"))
                .andExpect(jsonPath("$[0].customerId").doesNotExist());

        // Customer 2 cannot query Customer 1's queue estimate -> 403 Forbidden
        mockMvc.perform(get("/api/appointments/" + c2.id() + "/queue")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isForbidden());
    }

    private void confirmAppointmentAsStaff(Long appointmentId) {
        appointmentService.updateAppointmentStatusForStaff(appointmentId, AppointmentStatus.CONFIRMED);
    }

    private Appointment saveAppointment(
            Long customerId,
            ServiceOffering service,
            LocalDate date,
            LocalTime time,
            AppointmentStatus status
    ) {
        Appointment appointment = new Appointment();
        appointment.setAppointmentReference("QL-TEST-" + System.nanoTime());
        appointment.setCustomerId(customerId);
        appointment.setService(service);
        appointment.setAppointmentDate(date);
        appointment.setPreferredTime(time);
        appointment.setStatus(status);
        appointment.setPurpose("Integration test appointment");
        return appointmentRepository.save(appointment);
    }

    private String createJwt(Long userId, String email, String role, long ttlMs) {
        SecretKey key = Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8));
        Date now = new Date();
        Date expiry = new Date(now.getTime() + ttlMs);

        return Jwts.builder()
                .subject(email)
                .claim("userId", userId)
                .claim("email", email)
                .claim("role", role)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(key)
                .compact();
    }
}
