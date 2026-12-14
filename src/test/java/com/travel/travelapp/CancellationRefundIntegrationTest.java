package com.travel.travelapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.travel.travelapp.entity.AppUser;
import com.travel.travelapp.entity.Booking;
import com.travel.travelapp.entity.BookingSeat;
import com.travel.travelapp.entity.BookingStatus;
import com.travel.travelapp.entity.Bus;
import com.travel.travelapp.entity.BusType;
import com.travel.travelapp.entity.CancellationPolicy;
import com.travel.travelapp.entity.PaymentGateway;
import com.travel.travelapp.entity.PaymentMode;
import com.travel.travelapp.entity.PaymentStatus;
import com.travel.travelapp.entity.Route;
import com.travel.travelapp.entity.Seat;
import com.travel.travelapp.entity.TripSchedule;
import com.travel.travelapp.entity.UserRole;
import com.travel.travelapp.repository.BookingRepository;
import com.travel.travelapp.repository.BookingSeatRepository;
import com.travel.travelapp.repository.BusRepository;
import com.travel.travelapp.repository.CancellationPolicyRepository;
import com.travel.travelapp.repository.RouteRepository;
import com.travel.travelapp.repository.RouteReviewRepository;
import com.travel.travelapp.repository.SeatRepository;
import com.travel.travelapp.repository.TripScheduleRepository;
import com.travel.travelapp.repository.UserRepository;
import com.travel.travelapp.security.JwtService;
import com.travel.travelapp.service.BookingCutoffPolicy;
import com.travel.travelapp.support.MutableClock;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Refund on cancellation, through the real endpoints, with a clock the test moves.
 * Bookings are inserted directly as BOOKED + PAID so a cancel can be tried at any moment,
 * including minutes before departure when buying a new ticket is no longer allowed.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:cancellationrefund;DB_CLOSE_DELAY=-1;MODE=PostgreSQL")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(CancellationRefundIntegrationTest.TestBeans.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CancellationRefundIntegrationTest {

    private static final LocalDateTime DEPARTURE = LocalDateTime.of(2026, 12, 20, 8, 0);
    private static final BigDecimal FARE = new BigDecimal("330.00");
    private static final String PHONE = "9876543210";
    private static final AtomicInteger NEXT_IP = new AtomicInteger(1);

    @TestConfiguration
    static class TestBeans {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(Instant.now());
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private MutableClock clock;
    @Autowired private RouteRepository routeRepository;
    @Autowired private BusRepository busRepository;
    @Autowired private SeatRepository seatRepository;
    @Autowired private TripScheduleRepository tripScheduleRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingSeatRepository bookingSeatRepository;
    @Autowired private RouteReviewRepository routeReviewRepository;
    @Autowired private CancellationPolicyRepository policyRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private Route route;
    private Bus bus;
    private TripSchedule schedule;
    private AppUser customer;
    private String customerToken;
    private int nextSeat;

    @BeforeEach
    void setUp() {
        routeReviewRepository.deleteAll();
        bookingSeatRepository.deleteAll();
        bookingRepository.deleteAll();
        policyRepository.findAll().stream().filter(p -> p.getRoute() != null).forEach(policyRepository::delete);
        tripScheduleRepository.deleteAll();
        seatRepository.deleteAll();
        busRepository.deleteAll();
        routeRepository.deleteAll();

        route = new Route();
        route.setSource("Patna");
        route.setDestination("Gaya");
        route.setDistanceKm(110);
        route.setActive(true);
        route = routeRepository.save(route);

        bus = new Bus();
        bus.setBusNumber("BR01-NT-REFUND");
        bus.setBusType(BusType.AC);
        bus.setTotalSeats(40);
        bus.setActive(true);
        bus = busRepository.save(bus);
        for (int n = 1; n <= bus.getTotalSeats(); n++) {
            Seat seat = new Seat();
            seat.setBus(bus);
            seat.setSeatNumber(n);
            seat.setActive(true);
            seatRepository.save(seat);
        }

        schedule = new TripSchedule();
        schedule.setRoute(route);
        schedule.setBus(bus);
        schedule.setTravelDate(DEPARTURE.toLocalDate());
        schedule.setDepartureTime(DEPARTURE.toLocalTime());
        schedule.setArrivalTime(LocalTime.of(11, 0));
        schedule.setBoardingPoint("Patna Main Boarding Point");
        schedule.setDroppingPoint("Gaya Main Drop Point");
        schedule.setBaseFare(FARE);
        schedule.setActive(true);
        schedule = tripScheduleRepository.save(schedule);

        customer = user("refund-" + UUID.randomUUID() + "@example.com", UserRole.CUSTOMER);
        customerToken = jwtService.generateToken(customer);
        nextSeat = 1;
        at(DEPARTURE.minusDays(3));
    }

    // ----- slabs through the real cancel endpoint -----

    static Stream<Arguments> boundaries() {
        long h = 3_600;
        return Stream.of(
                Arguments.of(24 * h + 1, 90, "297.00"),
                Arguments.of(24 * h, 90, "297.00"),
                Arguments.of(24 * h - 1, 75, "247.50"),
                Arguments.of(12 * h + 1, 75, "247.50"),
                Arguments.of(12 * h, 75, "247.50"),
                Arguments.of(12 * h - 1, 50, "165.00"),
                Arguments.of(4 * h + 1, 50, "165.00"),
                Arguments.of(4 * h, 50, "165.00"),
                Arguments.of(4 * h - 1, 0, "0.00"),
                Arguments.of(1, 0, "0.00"));
    }

    @ParameterizedTest(name = "cancel {0}s before departure -> {1}% = {2}")
    @MethodSource("boundaries")
    void cancelStoresTheRefundOfTheSlabThatApplies(long secondsBefore, int percent, String refund) throws Exception {
        Booking booking = paidBooking();
        at(DEPARTURE.minusSeconds(secondsBefore));

        mockMvc.perform(delete("/api/bookings/{id}", booking.getId()).header("Authorization", bearer(customerToken)))
                .andExpect(status().isNoContent());

        Booking cancelled = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(cancelled.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.getRefundPercent()).isEqualTo(percent);
        assertThat(cancelled.getRefundAmount()).isEqualByComparingTo(refund);
        assertThat(cancelled.getCancelledAt()).isEqualTo(DEPARTURE.minusSeconds(secondsBefore));
    }

    @Test
    void cancelExactlyAtOrAfterDepartureIsRejectedAndChangesNothing() throws Exception {
        Booking booking = paidBooking();

        for (LocalDateTime moment : List.of(DEPARTURE, DEPARTURE.plusSeconds(1), DEPARTURE.plusHours(5))) {
            at(moment);
            mockMvc.perform(delete("/api/bookings/{id}", booking.getId()).header("Authorization", bearer(customerToken)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value(
                            "This bus has already departed, so the booking can no longer be cancelled"));
            mockMvc.perform(post("/api/tickets/cancel").with(clientIp())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("pnr", booking.getPnr(), "phone", PHONE))))
                    .andExpect(status().isBadRequest());
        }

        Booking unchanged = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(unchanged.getBookingStatus()).isEqualTo(BookingStatus.BOOKED);
        assertThat(unchanged.getRefundAmount()).isNull();
    }

    // ----- quotes -----

    @Test
    void quoteMatchesWhatTheCancelStoresAndChangesNothing() throws Exception {
        Booking booking = paidBooking();
        at(DEPARTURE.minusHours(20)); // 75%

        mockMvc.perform(get("/api/bookings/{id}/refund-quote", booking.getId()).header("Authorization", bearer(customerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountPaid").value(330.0))
                .andExpect(jsonPath("$.refundAmount").value(247.5))
                .andExpect(jsonPath("$.refundPercent").value(75))
                .andExpect(jsonPath("$.slabMinHoursBefore").value(12));
        mockMvc.perform(post("/api/tickets/refund-quote").with(clientIp())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("pnr", booking.getPnr(), "phone", PHONE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refundAmount").value(247.5));
        assertThat(bookingRepository.findById(booking.getId()).orElseThrow().getBookingStatus())
                .isEqualTo(BookingStatus.BOOKED);

        mockMvc.perform(post("/api/tickets/cancel").with(clientIp())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("pnr", booking.getPnr(), "phone", PHONE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.refundAmount").value(247.5))
                .andExpect(jsonPath("$.refundPercent").value(75));
    }

    @Test
    void someoneElsesBookingCannotBeQuoted() throws Exception {
        Booking booking = paidBooking();
        String strangerToken = jwtService.generateToken(user("stranger-" + UUID.randomUUID() + "@example.com", UserRole.CUSTOMER));
        mockMvc.perform(get("/api/bookings/{id}/refund-quote", booking.getId()).header("Authorization", bearer(strangerToken)))
                .andExpect(status().is4xxClientError());
    }

    // ----- who gets what -----

    @Test
    void payOnBoardBookingGetsNothingBackBecauseNothingWasPaid() throws Exception {
        Booking booking = booking(PaymentMode.PAY_ON_BOARD, PaymentStatus.PENDING);
        at(DEPARTURE.minusDays(2)); // 90% slab

        mockMvc.perform(delete("/api/bookings/{id}", booking.getId()).header("Authorization", bearer(customerToken)))
                .andExpect(status().isNoContent());

        Booking cancelled = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(cancelled.getRefundAmount()).isEqualByComparingTo("0.00");
        assertThat(cancelled.getRefundPercent()).isEqualTo(90);
    }

    @Test
    void adminCancellationRefundsInFull() throws Exception {
        Booking booking = paidBooking();
        at(DEPARTURE.minusHours(1)); // a customer would get 0% here
        String adminToken = jwtService.generateToken(user("admin-" + UUID.randomUUID() + "@example.com", UserRole.ADMIN));

        mockMvc.perform(delete("/api/bookings/{id}", booking.getId()).header("Authorization", bearer(adminToken)))
                .andExpect(status().isNoContent());

        Booking cancelled = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(cancelled.getRefundPercent()).isEqualTo(100);
        assertThat(cancelled.getRefundAmount()).isEqualByComparingTo("330.00");
    }

    @Test
    void routeOverrideReplacesTheDefaultPolicy() throws Exception {
        CancellationPolicy override = new CancellationPolicy();
        override.setName("Patna-Gaya festival policy");
        override.setRoute(route);
        override.addSlab(48, 100);
        override.addSlab(0, 20);
        policyRepository.save(override);

        mockMvc.perform(get("/api/schedules/{id}/cancellation-policy", schedule.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.policyName").value("Patna-Gaya festival policy"))
                .andExpect(jsonPath("$.rows.length()").value(2))
                .andExpect(jsonPath("$.rows[1].refundPercent").value(20));

        Booking booking = paidBooking();
        at(DEPARTURE.minusHours(30)); // default would be 90%; the override says 20%
        mockMvc.perform(delete("/api/bookings/{id}", booking.getId()).header("Authorization", bearer(customerToken)))
                .andExpect(status().isNoContent());
        assertThat(bookingRepository.findById(booking.getId()).orElseThrow().getRefundPercent()).isEqualTo(20);
    }

    @Test
    void policyTableIsPublicAndMarksTheRowThatAppliesNow() throws Exception {
        at(DEPARTURE.minusHours(20));
        mockMvc.perform(get("/api/schedules/{id}/cancellation-policy", schedule.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departureAt").value("2026-12-20T08:00:00"))
                .andExpect(jsonPath("$.rows[0].minHoursBefore").value(24))
                .andExpect(jsonPath("$.rows[0].until").value("2026-12-19T08:00:00"))
                .andExpect(jsonPath("$.rows[0].passed").value(true))
                .andExpect(jsonPath("$.rows[1].appliesNow").value(true))
                .andExpect(jsonPath("$.rows[1].from").value("2026-12-19T08:00:00"))
                .andExpect(jsonPath("$.rows[1].until").value("2026-12-19T20:00:00"))
                .andExpect(jsonPath("$.rows[2].appliesNow").value(false))
                .andExpect(jsonPath("$.rows[3].refundPercent").value(0));
    }

    // ----- idempotency and concurrency -----

    @Test
    void secondCancelIsRefusedAndTheFirstRefundStands() throws Exception {
        Booking booking = paidBooking();
        at(DEPARTURE.minusDays(2)); // 90%
        mockMvc.perform(delete("/api/bookings/{id}", booking.getId()).header("Authorization", bearer(customerToken)))
                .andExpect(status().isNoContent());

        at(DEPARTURE.minusHours(5)); // would be 50% now
        mockMvc.perform(delete("/api/bookings/{id}", booking.getId()).header("Authorization", bearer(customerToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Booking already cancelled"));
        mockMvc.perform(post("/api/tickets/cancel").with(clientIp())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("pnr", booking.getPnr(), "phone", PHONE))))
                .andExpect(status().isBadRequest());

        Booking cancelled = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(cancelled.getRefundPercent()).isEqualTo(90);
        assertThat(cancelled.getRefundAmount()).isEqualByComparingTo("297.00");
        assertThat(cancelled.getCancelledAt()).isEqualTo(DEPARTURE.minusDays(2));
    }

    @Test
    void twoSimultaneousCancelsRefundOnce() throws Exception {
        Booking booking = paidBooking();
        at(DEPARTURE.minusDays(2));

        List<Integer> statuses = runTogether(
                () -> mockMvc.perform(delete("/api/bookings/{id}", booking.getId())
                                .header("Authorization", bearer(customerToken)))
                        .andReturn().getResponse().getStatus(),
                () -> mockMvc.perform(post("/api/tickets/cancel").with(clientIp())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(Map.of("pnr", booking.getPnr(), "phone", PHONE))))
                        .andReturn().getResponse().getStatus());

        // Exactly one cancel wins (DELETE answers 204, the PNR cancel 200); the other waits on the
        // trip row lock, then sees CANCELLED and gets 400.
        assertThat(statuses).isIn(List.of(204, 400), List.of(400, 200));
        Booking cancelled = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(cancelled.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.getRefundAmount()).isEqualByComparingTo("297.00");
    }

    @Test
    void cancelRacingANewBookingForTheSameSeatNeverDoubleSellsIt() throws Exception {
        at(DEPARTURE.minusDays(2)); // booking is open
        String otherToken = jwtService.generateToken(user("racer-" + UUID.randomUUID() + "@example.com", UserRole.CUSTOMER));

        for (int round = 0; round < 5; round++) {
            Booking existing = paidBooking();
            int seat = existing.getBookingSeats().get(0).getSeat().getSeatNumber();

            List<Integer> statuses = runTogether(
                    () -> mockMvc.perform(delete("/api/bookings/{id}", existing.getId())
                                    .header("Authorization", bearer(customerToken)))
                            .andReturn().getResponse().getStatus(),
                    () -> mockMvc.perform(post("/api/bookings")
                                    .header("Authorization", bearer(otherToken))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(json(payOnBoardRequest(seat))))
                            .andReturn().getResponse().getStatus());

            int cancelStatus = statuses.get(0);
            int bookStatus = statuses.get(1);
            assertThat(cancelStatus).isEqualTo(204);
            // Either the new booking ran first (seat still taken -> 409) or after the cancel (201).
            assertThat(bookStatus).isIn(201, 409);

            long holders = bookingRepository.findAll().stream()
                    .map(b -> bookingRepository.findDetailedById(b.getId()).orElseThrow())
                    .filter(b -> b.getBookingStatus() == BookingStatus.BOOKED)
                    .filter(b -> b.getBookingSeats().stream()
                            .anyMatch(bs -> bs.getSeat().getSeatNumber() == seat))
                    .count();
            assertThat(holders).isEqualTo(bookStatus == 201 ? 1 : 0);
        }
    }

    // ----- helpers -----

    private void at(LocalDateTime indianLocalTime) {
        clock.set(indianLocalTime.atZone(BookingCutoffPolicy.SERVICE_ZONE).toInstant());
    }

    private Booking paidBooking() {
        return booking(PaymentMode.ONLINE, PaymentStatus.PAID);
    }

    /** A confirmed booking for the next free seat, as if it had been bought earlier. */
    private Booking booking(PaymentMode mode, PaymentStatus paymentStatus) {
        int seatNumber = nextSeat++;
        Seat seat = seatRepository.findAll().stream()
                .filter(s -> s.getBus().getId().equals(bus.getId()) && s.getSeatNumber() == seatNumber)
                .findFirst().orElseThrow();
        Booking booking = new Booking();
        booking.setTripSchedule(schedule);
        booking.setBookedByUser(customer);
        booking.setPassengerName("Refund Tester");
        booking.setPassengerPhone(PHONE);
        booking.setPaymentMode(mode);
        booking.setPaymentStatus(paymentStatus);
        booking.setPaymentGateway(mode == PaymentMode.ONLINE ? PaymentGateway.MOCK : null);
        booking.setAmount(FARE);
        booking.setBookedAt(DEPARTURE.minusDays(5));
        booking.setBookingStatus(BookingStatus.BOOKED);
        booking.setPnr("NT" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase()
                .replace('0', 'A').replace('1', 'B').replace('O', 'C').replace('I', 'D'));
        BookingSeat bookingSeat = new BookingSeat();
        bookingSeat.setBooking(booking);
        bookingSeat.setSeat(seat);
        bookingSeat.setActive(true);
        booking.setBookingSeats(new ArrayList<>(List.of(bookingSeat)));
        return bookingRepository.save(booking);
    }

    private Map<String, Object> payOnBoardRequest(int seat) {
        Map<String, Object> request = new HashMap<>();
        request.put("tripScheduleId", schedule.getId());
        request.put("seatNumber", seat);
        request.put("passengerName", "Second Buyer");
        request.put("passengerPhone", "9123456780");
        request.put("paymentMode", "PAY_ON_BOARD");
        return request;
    }

    /** Starts both calls at the same moment and returns their statuses in order. */
    private static List<Integer> runTogether(Callable<Integer> first, Callable<Integer> second) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> a = executor.submit(() -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                return first.call();
            });
            Future<Integer> b = executor.submit(() -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                return second.call();
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            return List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    private AppUser user(String email, UserRole role) {
        AppUser user = new AppUser();
        user.setName("Refund Tester");
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setRole(role);
        user.setActive(true);
        user.setEmailVerified(true);
        return userRepository.save(user);
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor clientIp() {
        String ip = "10.30.0." + NEXT_IP.getAndIncrement();
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
