package com.travel.travelapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.travel.travelapp.entity.AppUser;
import com.travel.travelapp.entity.Booking;
import com.travel.travelapp.entity.BookingStatus;
import com.travel.travelapp.entity.Bus;
import com.travel.travelapp.entity.BusType;
import com.travel.travelapp.entity.Gender;
import com.travel.travelapp.entity.Route;
import com.travel.travelapp.entity.Seat;
import com.travel.travelapp.entity.TripSchedule;
import com.travel.travelapp.entity.UserRole;
import com.travel.travelapp.repository.BookingRepository;
import com.travel.travelapp.repository.BookingSeatRepository;
import com.travel.travelapp.repository.BusRepository;
import com.travel.travelapp.repository.RouteRepository;
import com.travel.travelapp.repository.RouteReviewRepository;
import com.travel.travelapp.repository.SeatRepository;
import com.travel.travelapp.repository.TripScheduleRepository;
import com.travel.travelapp.repository.UserRepository;
import com.travel.travelapp.security.JwtService;
import com.travel.travelapp.service.GuestBookingTokens;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Guest checkout (no account), PNR assignment, and ticket lookup / cancel by PNR + phone.
 * Each test uses its own client IP so the per-IP rate limits of one test never affect another.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class GuestBookingIntegrationTest {

    private static final String PHONE = "9876543210";
    private static final String NOT_FOUND = "No booking matches this PNR and mobile number";
    private static final AtomicInteger NEXT_IP = new AtomicInteger(1);

    @Autowired private MockMvc mockMvc;
    @Autowired private RouteRepository routeRepository;
    @Autowired private BusRepository busRepository;
    @Autowired private TripScheduleRepository tripScheduleRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingSeatRepository bookingSeatRepository;
    @Autowired private SeatRepository seatRepository;
    @Autowired private RouteReviewRepository routeReviewRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private Long tripScheduleId;
    private String clientIp;

    @BeforeEach
    void setUp() {
        routeReviewRepository.deleteAll();
        bookingSeatRepository.deleteAll();
        bookingRepository.deleteAll();
        tripScheduleRepository.deleteAll();
        seatRepository.deleteAll();
        busRepository.deleteAll();
        routeRepository.deleteAll();

        Route route = new Route();
        route.setSource("Patna");
        route.setDestination("Gaya");
        route.setDistanceKm(110);
        route.setActive(true);
        route = routeRepository.save(route);

        Bus bus = new Bus();
        bus.setBusNumber("BR01-NT-GUEST");
        bus.setBusType(BusType.AC);
        bus.setTotalSeats(40);
        bus.setActive(true);
        bus = busRepository.save(bus);

        for (int seatNumber = 1; seatNumber <= bus.getTotalSeats(); seatNumber++) {
            Seat seat = new Seat();
            seat.setBus(bus);
            seat.setSeatNumber(seatNumber);
            seat.setActive(true);
            seatRepository.save(seat);
        }

        TripSchedule schedule = new TripSchedule();
        schedule.setRoute(route);
        schedule.setBus(bus);
        schedule.setTravelDate(LocalDate.now().plusDays(1));
        schedule.setDepartureTime(LocalTime.of(8, 0));
        schedule.setArrivalTime(LocalTime.of(11, 0));
        schedule.setBoardingPoint("Patna Gandhi Maidan Gate 2");
        schedule.setDroppingPoint("Gaya Bus Stand Platform 1");
        schedule.setBaseFare(new BigDecimal("200.00"));
        schedule.setActive(true);
        tripScheduleId = tripScheduleRepository.save(schedule).getId();

        clientIp = "10.20.0." + NEXT_IP.getAndIncrement();
    }

    // ----- guest checkout -----

    @Test
    void guestCanBookEndToEndAndFindTheTicketByPnrAndPhone() throws Exception {
        JsonNode lock = guestLock(7, "+91 98765 43210");
        long bookingId = lock.at("/booking/bookingId").asLong();
        String token = lock.at("/guestToken").asText();
        assertThat(lock.at("/booking/bookingStatus").asText()).isEqualTo("LOCKED");
        assertThat(lock.at("/booking/passengerPhone").asText()).isEqualTo(PHONE); // normalized
        assertThat(lock.at("/booking/pnr").isNull()).isTrue(); // no PNR while only locked

        // The seat is held for everyone else.
        mockMvc.perform(get("/api/schedules/{id}/seats", tripScheduleId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableSeats[?(@ == 7)]").isEmpty());

        // Only the hash of the token is stored.
        Booking stored = bookingRepository.findById(bookingId).orElseThrow();
        assertThat(stored.getBookedByUser()).isNull();
        assertThat(stored.getGuestTokenHash()).isEqualTo(GuestBookingTokens.hash(token)).isNotEqualTo(token);

        String pnr = payAsGuest(bookingId, token);
        assertThat(pnr).matches("^NT[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{8}$");

        Booking confirmed = bookingRepository.findDetailedById(bookingId).orElseThrow();
        assertThat(confirmed.getBookingStatus()).isEqualTo(BookingStatus.BOOKED);
        assertThat(confirmed.getGuestTokenHash()).isNull(); // the token is spent
        assertThat(confirmed.getBookingSeats().get(0).getPassengerName()).isEqualTo("Priya Sharma");
        assertThat(confirmed.getBookingSeats().get(0).getPassengerGender()).isEqualTo(Gender.FEMALE);

        // Lookup is case/space tolerant on the PNR and accepts +91 on the phone.
        mockMvc.perform(fromClient(post("/api/tickets/lookup"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("pnr", " " + pnr.toLowerCase() + " ", "phone", "+91 98765-43210"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pnr").value(pnr))
                .andExpect(jsonPath("$.bookingStatus").value("BOOKED"))
                .andExpect(jsonPath("$.source").value("Patna"))
                .andExpect(jsonPath("$.passengers[0].seatNumber").value(7))
                .andExpect(jsonPath("$.passengers[0].name").value("Priya Sharma"))
                .andExpect(jsonPath("$.passengers[0].age").value(28))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.cancellable").value(true))
                .andExpect(jsonPath("$.bookingId").doesNotExist())
                .andExpect(jsonPath("$.paymentSessionId").doesNotExist());
    }

    @Test
    void wrongPhoneGetsExactlyTheSameAnswerAsWrongPnr() throws Exception {
        JsonNode lock = guestLock(3, PHONE);
        String pnr = payAsGuest(lock.at("/booking/bookingId").asLong(), lock.at("/guestToken").asText());

        MvcResult wrongPhone = lookup(pnr, "9123456780");
        MvcResult wrongPnr = lookup("NTAAAAAAAA", PHONE);
        MvcResult malformedPnr = lookup("hello", PHONE);

        for (MvcResult result : List.of(wrongPhone, wrongPnr, malformedPnr)) {
            assertThat(result.getResponse().getStatus()).isEqualTo(404);
            assertThat(errorOf(result)).isEqualTo(NOT_FOUND);
        }
    }

    @Test
    void concurrentGuestLocksOnTheSameSeatLetExactlyOneThrough() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> attempt = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            return mockMvc.perform(fromClient(post("/api/guest/bookings/locks"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(guestRequest(9, PHONE))))
                    .andReturn().getResponse().getStatus();
        };

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = executor.submit(attempt);
            Future<Integer> second = executor.submit(attempt);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Integer> statuses = new ArrayList<>(List.of(
                    first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)));

            assertThat(statuses).containsExactlyInAnyOrder(201, 409);
            assertThat(bookingRepository.findAll()).hasSize(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void guestLockCannotBeUsedWithoutTheRightToken() throws Exception {
        JsonNode lock = guestLock(11, PHONE);
        long bookingId = lock.at("/booking/bookingId").asLong();
        String otherToken = GuestBookingTokens.newToken();

        mockMvc.perform(post("/api/guest/bookings/locks/{id}/payments/checkout", bookingId))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/guest/bookings/locks/{id}/payments/checkout", bookingId)
                        .header("X-Guest-Token", otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Booking not found"));
        mockMvc.perform(delete("/api/guest/bookings/locks/{id}", bookingId)
                        .header("X-Guest-Token", otherToken))
                .andExpect(status().isNotFound());

        assertThat(bookingRepository.findById(bookingId)).isPresent(); // still held

        // The real token releases it, and the seat is free again.
        mockMvc.perform(delete("/api/guest/bookings/locks/{id}", bookingId)
                        .header("X-Guest-Token", lock.at("/guestToken").asText()))
                .andExpect(status().isNoContent());
        assertThat(bookingRepository.findById(bookingId)).isEmpty();
    }

    @Test
    void guestTokenCannotOpenASignedInCustomersLock() throws Exception {
        String customerToken = customerToken();
        Map<String, Object> request = new HashMap<>();
        request.put("tripScheduleId", tripScheduleId);
        request.put("seatNumber", 4);
        request.put("passengerName", "Ankit Kumar");
        request.put("passengerPhone", PHONE);
        request.put("paymentMode", "ONLINE");
        JsonNode lock = readJson(mockMvc.perform(post("/api/bookings/locks")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isCreated())
                .andReturn());

        String anyGuestToken = guestLock(5, PHONE).at("/guestToken").asText();
        mockMvc.perform(post("/api/guest/bookings/locks/{id}/payments/checkout", lock.at("/bookingId").asLong())
                        .header("X-Guest-Token", anyGuestToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void guestLockRejectsInvalidPhoneAndMismatchedPassengers() throws Exception {
        mockMvc.perform(fromClient(post("/api/guest/bookings/locks"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(guestRequest(2, "12345"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Enter a valid 10-digit Indian mobile number"));

        Map<String, Object> twoSeatsOnePassenger = guestRequest(2, PHONE);
        twoSeatsOnePassenger.put("seatNumbers", List.of(2, 3));
        mockMvc.perform(fromClient(post("/api/guest/bookings/locks"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(twoSeatsOnePassenger)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Add one passenger for each selected seat"));

        assertThat(bookingRepository.findAll()).isEmpty();
    }

    // ----- PNR + cancel -----

    @Test
    void ticketCanBeCancelledWithPnrAndPhoneWhichFreesTheSeat() throws Exception {
        JsonNode lock = guestLock(15, PHONE);
        String pnr = payAsGuest(lock.at("/booking/bookingId").asLong(), lock.at("/guestToken").asText());

        mockMvc.perform(fromClient(post("/api/tickets/cancel"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("pnr", pnr, "phone", "9123456780"))))
                .andExpect(status().isNotFound()); // wrong phone cancels nothing

        mockMvc.perform(fromClient(post("/api/tickets/cancel"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("pnr", pnr, "phone", PHONE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellable").value(false));

        mockMvc.perform(get("/api/schedules/{id}/seats", tripScheduleId))
                .andExpect(jsonPath("$.availableSeats[?(@ == 15)]").isNotEmpty());

        mockMvc.perform(fromClient(post("/api/tickets/cancel"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("pnr", pnr, "phone", PHONE))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void signedInPayOnBoardBookingAlsoGetsAPnr() throws Exception {
        Map<String, Object> request = new HashMap<>();
        request.put("tripScheduleId", tripScheduleId);
        request.put("seatNumber", 20);
        request.put("passengerName", "Ankit Kumar");
        request.put("passengerPhone", PHONE);
        request.put("paymentMode", "PAY_ON_BOARD");
        request.put("passengers", List.of(Map.of("name", "Ankit Kumar", "age", 30, "gender", "MALE")));

        JsonNode booking = readJson(mockMvc.perform(post("/api/bookings")
                        .header("Authorization", "Bearer " + customerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isCreated())
                .andReturn());

        String pnr = booking.at("/pnr").asText();
        assertThat(pnr).matches("^NT[A-Z2-9]{8}$");
        assertThat(lookup(pnr, PHONE).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void eleventhLookupFromOneIpWithinTenMinutesIsRateLimited() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertThat(lookup("NTAAAAAAAA", PHONE).getResponse().getStatus()).isEqualTo(404);
        }
        mockMvc.perform(fromClient(post("/api/tickets/lookup"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("pnr", "NTAAAAAAAA", "phone", PHONE))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        // Another IP is unaffected.
        clientIp = "10.99.0.1";
        assertThat(lookup("NTAAAAAAAA", PHONE).getResponse().getStatus()).isEqualTo(404);
    }

    // ----- helpers -----

    private JsonNode guestLock(int seat, String phone) throws Exception {
        return readJson(mockMvc.perform(fromClient(post("/api/guest/bookings/locks"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(guestRequest(seat, phone))))
                .andExpect(status().isCreated())
                .andReturn());
    }

    /** checkout -> verify with the guest token; returns the PNR. */
    private String payAsGuest(long bookingId, String token) throws Exception {
        JsonNode checkout = readJson(mockMvc.perform(
                        post("/api/guest/bookings/locks/{id}/payments/checkout", bookingId)
                                .header("X-Guest-Token", token))
                .andExpect(status().isOk())
                .andReturn());

        JsonNode verified = readJson(mockMvc.perform(
                        post("/api/guest/bookings/locks/{id}/payments/verify", bookingId)
                                .header("X-Guest-Token", token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(Map.of(
                                        "paymentSessionId", checkout.at("/paymentSessionId").asText(),
                                        "gatewayPaymentReference", "mock-" + UUID.randomUUID()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("BOOKED"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andReturn());

        // Once confirmed, the token no longer opens anything.
        mockMvc.perform(post("/api/guest/bookings/locks/{id}/payments/checkout", bookingId)
                        .header("X-Guest-Token", token))
                .andExpect(status().isNotFound());
        return verified.at("/pnr").asText();
    }

    private MvcResult lookup(String pnr, String phone) throws Exception {
        return mockMvc.perform(fromClient(post("/api/tickets/lookup"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("pnr", pnr, "phone", phone))))
                .andReturn();
    }

    private Map<String, Object> guestRequest(int seat, String phone) {
        Map<String, Object> request = new HashMap<>();
        request.put("tripScheduleId", tripScheduleId);
        request.put("seatNumbers", List.of(seat));
        request.put("contactPhone", phone);
        request.put("contactEmail", "Guest@Example.com");
        request.put("passengers", List.of(Map.of("name", "Priya Sharma", "age", 28, "gender", "FEMALE")));
        return request;
    }

    private MockHttpServletRequestBuilder fromClient(MockHttpServletRequestBuilder builder) {
        String ip = clientIp;
        return builder.with(request -> {
            request.setRemoteAddr(ip);
            return request;
        });
    }

    private String customerToken() {
        AppUser user = new AppUser();
        user.setName("Test Customer");
        user.setEmail("guest-test-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setRole(UserRole.CUSTOMER);
        user.setActive(true);
        user.setEmailVerified(true);
        return jwtService.generateToken(userRepository.save(user));
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String errorOf(MvcResult result) throws Exception {
        return readJson(result).at("/error").asText();
    }
}
