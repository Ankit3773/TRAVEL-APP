package com.travel.travelapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.travel.travelapp.entity.AppUser;
import com.travel.travelapp.entity.Bus;
import com.travel.travelapp.entity.BusType;
import com.travel.travelapp.entity.Route;
import com.travel.travelapp.entity.Seat;
import com.travel.travelapp.entity.StopSource;
import com.travel.travelapp.entity.StopType;
import com.travel.travelapp.entity.TripSchedule;
import com.travel.travelapp.entity.TripScheduleStop;
import com.travel.travelapp.entity.UserRole;
import com.travel.travelapp.repository.BookingRepository;
import com.travel.travelapp.repository.BookingSeatRepository;
import com.travel.travelapp.repository.BusRepository;
import com.travel.travelapp.repository.RouteRepository;
import com.travel.travelapp.repository.RouteReviewRepository;
import com.travel.travelapp.repository.SeatRepository;
import com.travel.travelapp.repository.TripScheduleRepository;
import com.travel.travelapp.repository.TripScheduleStopRepository;
import com.travel.travelapp.repository.UserRepository;
import com.travel.travelapp.security.JwtService;
import com.travel.travelapp.service.ScheduleStopService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Boarding and dropping points: listing, server-side checks on booking, and display. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:schedulestops;DB_CLOSE_DELAY=-1;MODE=PostgreSQL")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ScheduleStopIntegrationTest {

    private static final String PHONE = "9876543210";
    private static final AtomicInteger NEXT_IP = new AtomicInteger(1);

    @Autowired private MockMvc mockMvc;
    @Autowired private RouteRepository routeRepository;
    @Autowired private BusRepository busRepository;
    @Autowired private SeatRepository seatRepository;
    @Autowired private TripScheduleRepository tripScheduleRepository;
    @Autowired private TripScheduleStopRepository stopRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingSeatRepository bookingSeatRepository;
    @Autowired private RouteReviewRepository routeReviewRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ScheduleStopService scheduleStopService;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private Route route;
    private Bus bus;
    private TripSchedule schedule;
    private TripSchedule otherSchedule;
    private String token;

    @BeforeEach
    void setUp() {
        routeReviewRepository.deleteAll();
        bookingSeatRepository.deleteAll();
        bookingRepository.deleteAll();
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
        bus.setBusNumber("BR01-NT-STOPS");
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

        schedule = schedule(LocalDate.now().plusDays(2), LocalTime.of(8, 0));
        otherSchedule = schedule(LocalDate.now().plusDays(3), LocalTime.of(8, 0));
        scheduleStopService.ensureStops(schedule);
        scheduleStopService.ensureStops(otherSchedule);

        AppUser user = new AppUser();
        user.setName("Stop Tester");
        user.setEmail("stops-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setRole(UserRole.CUSTOMER);
        user.setActive(true);
        user.setEmailVerified(true);
        token = jwtService.generateToken(userRepository.save(user));
    }

    @AfterEach
    void restoreSampleFlag() {
        ReflectionTestUtils.setField(scheduleStopService, "sampleStopsEnabled", true);
    }

    // ----- listing -----

    @Test
    void stopsArePublicAndListedInTimeOrderWithTheirTimes() throws Exception {
        mockMvc.perform(get("/api/schedules/{id}/stops", schedule.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.boarding.length()").value(3))
                .andExpect(jsonPath("$.boarding[0].name").value("Gandhi Maidan (Gate 2)"))
                .andExpect(jsonPath("$.boarding[0].type").value("BOARDING"))
                .andExpect(jsonPath("$.boarding[0].sample").value(true))
                .andExpect(jsonPath("$.boarding[0].time").value(schedule.getTravelDate() + "T08:00:00"))
                .andExpect(jsonPath("$.boarding[2].name").value("Mithapur Bus Stand"))
                .andExpect(jsonPath("$.boarding[2].time").value(schedule.getTravelDate() + "T08:30:00"))
                .andExpect(jsonPath("$.boarding[0].landmark").value(org.hamcrest.Matchers.startsWith("Sample stop")))
                .andExpect(jsonPath("$.dropping.length()").value(2))
                .andExpect(jsonPath("$.dropping[0].type").value("DROPPING"))
                .andExpect(jsonPath("$.dropping[1].time").value(schedule.getTravelDate() + "T11:00:00"));
    }

    @Test
    void withoutSampleDataEachTripGetsItsOwnBoardingAndDroppingPoint() {
        ReflectionTestUtils.setField(scheduleStopService, "sampleStopsEnabled", false);
        TripSchedule plain = schedule(LocalDate.now().plusDays(4), LocalTime.of(22, 0));
        plain.setArrivalTime(LocalTime.of(1, 30));
        plain.setArrivesNextDay(true);
        plain = tripScheduleRepository.save(plain);
        scheduleStopService.ensureStops(plain);

        List<TripScheduleStop> stops = stopRepository.findByTripScheduleIdOrderByStopAtAscIdAsc(plain.getId());
        assertThat(stops).extracting(TripScheduleStop::getStopType).containsExactly(StopType.BOARDING, StopType.DROPPING);
        assertThat(stops).allMatch(stop -> stop.getSource() == StopSource.GENERATED);
        assertThat(stops.get(0).getName()).isEqualTo("Patna Main Boarding Point");
        assertThat(stops.get(1).getStopAt()).isEqualTo(LocalDateTime.of(plain.getTravelDate().plusDays(1), LocalTime.of(1, 30)));

        // An admin edit of the schedule's text and time flows into the same stop rows.
        plain.setBoardingPoint("Mithapur Bus Stand");
        plain.setDepartureTime(LocalTime.of(21, 30));
        plain = tripScheduleRepository.save(plain);
        scheduleStopService.ensureStops(plain);
        List<TripScheduleStop> updated = stopRepository.findByTripScheduleIdOrderByStopAtAscIdAsc(plain.getId());
        assertThat(updated).extracting(TripScheduleStop::getId).containsExactlyElementsOf(
                stops.stream().map(TripScheduleStop::getId).toList());
        assertThat(updated.get(0).getName()).isEqualTo("Mithapur Bus Stand");
        assertThat(updated.get(0).getStopAt().toLocalTime()).isEqualTo(LocalTime.of(21, 30));
    }

    // ----- server-side checks -----

    @Test
    void bookingWithoutABoardingPointIsRejected() throws Exception {
        book(request(5, null, stop(schedule, StopType.DROPPING)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Choose a boarding point"));
        book(request(5, stop(schedule, StopType.BOARDING), null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Choose a dropping point"));
        assertThat(bookingRepository.count()).isZero();
    }

    @Test
    void stopFromAnotherTripIsRejected() throws Exception {
        book(request(5, stop(otherSchedule, StopType.BOARDING), stop(schedule, StopType.DROPPING)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Choose a boarding point from this bus's list"));
        book(request(5, stop(schedule, StopType.BOARDING), stop(otherSchedule, StopType.DROPPING)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Choose a dropping point from this bus's list"));
        assertThat(bookingRepository.count()).isZero();
    }

    @Test
    void stopOfTheWrongTypeOrUnknownIdIsRejected() throws Exception {
        Long dropping = stop(schedule, StopType.DROPPING);
        book(request(5, dropping, dropping))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Choose a boarding point from this bus's list"));
        book(request(5, 999_999L, dropping)).andExpect(status().isBadRequest());
    }

    @Test
    void guestBookingIsCheckedTheSameWay() throws Exception {
        Map<String, Object> guest = new HashMap<>();
        guest.put("tripScheduleId", schedule.getId());
        guest.put("seatNumbers", List.of(9));
        guest.put("contactPhone", PHONE);
        guest.put("passengers", List.of(Map.of("name", "Priya Sharma", "age", 28, "gender", "FEMALE")));

        guestLock(guest).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Choose a boarding point"));

        guest.put("boardingStopId", stop(otherSchedule, StopType.BOARDING));
        guest.put("droppingStopId", stop(schedule, StopType.DROPPING));
        guestLock(guest).andExpect(status().isBadRequest());

        guest.put("boardingStopId", stop(schedule, StopType.BOARDING));
        guestLock(guest).andExpect(status().isCreated())
                .andExpect(jsonPath("$.booking.boardingStop.name").value("Gandhi Maidan (Gate 2)"));
    }

    @Test
    void tripWithoutStopsKeepsTheOldBehaviour() throws Exception {
        TripSchedule noStops = schedule(LocalDate.now().plusDays(5), LocalTime.of(9, 0));
        Map<String, Object> request = request(5, null, null);
        request.put("tripScheduleId", noStops.getId());
        book(request).andExpect(status().isCreated());

        request.put("seatNumber", 6);
        request.put("boardingStopId", stop(schedule, StopType.BOARDING));
        book(request).andExpect(status().isBadRequest());
    }

    // ----- seat locking is unchanged -----

    @Test
    void aRejectedStopDoesNotHoldTheSeatAndTheSeatCanBeSoldOnceOnly() throws Exception {
        book(request(12, stop(otherSchedule, StopType.BOARDING), stop(schedule, StopType.DROPPING)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/schedules/{id}/seats", schedule.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookedSeats.length()").value(0))
                .andExpect(jsonPath("$.lockedSeats.length()").value(0));

        Map<String, Object> valid = request(12, stop(schedule, StopType.BOARDING), stop(schedule, StopType.DROPPING));
        book(valid).andExpect(status().isCreated());
        book(valid).andExpect(status().isConflict());
    }

    // ----- shown to the passenger -----

    @Test
    void confirmationAndPnrLookupShowTheChosenBoardingPointAndTime() throws Exception {
        List<TripScheduleStop> boarding = stopRepository.findByTripScheduleIdOrderByStopAtAscIdAsc(schedule.getId())
                .stream().filter(s -> s.getStopType() == StopType.BOARDING).toList();
        TripScheduleStop junction = boarding.get(1);

        JsonNode booking = objectMapper.readTree(book(request(14, junction.getId(), stop(schedule, StopType.DROPPING)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.boardingStop.name").value("Patna Junction"))
                .andExpect(jsonPath("$.boardingStop.time").value(schedule.getTravelDate() + "T08:15:00"))
                .andReturn().getResponse().getContentAsString());

        mockMvc.perform(post("/api/tickets/lookup").with(clientIp())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("pnr", booking.get("pnr").asText(), "phone", PHONE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.boardingStop.name").value("Patna Junction"))
                .andExpect(jsonPath("$.boardingStop.landmark").value("Sample stop - Mahavir Mandir side"))
                .andExpect(jsonPath("$.boardingStop.time").value(schedule.getTravelDate() + "T08:15:00"))
                .andExpect(jsonPath("$.droppingStop.type").value("DROPPING"));

        mockMvc.perform(get("/api/my-bookings").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].boardingStop.name").value("Patna Junction"));
    }

    // ----- helpers -----

    private TripSchedule schedule(LocalDate date, LocalTime departure) {
        TripSchedule created = new TripSchedule();
        created.setRoute(route);
        created.setBus(bus);
        created.setTravelDate(date);
        created.setDepartureTime(departure);
        created.setArrivalTime(departure.plusHours(3));
        created.setBoardingPoint("Patna Main Boarding Point");
        created.setDroppingPoint("Gaya Main Drop Point");
        created.setBaseFare(new BigDecimal("330.00"));
        created.setActive(true);
        return tripScheduleRepository.save(created);
    }

    private Long stop(TripSchedule owner, StopType type) {
        return stopRepository.findByTripScheduleIdOrderByStopAtAscIdAsc(owner.getId()).stream()
                .filter(s -> s.getStopType() == type)
                .findFirst().orElseThrow().getId();
    }

    private Map<String, Object> request(int seat, Long boardingStopId, Long droppingStopId) {
        Map<String, Object> request = new HashMap<>();
        request.put("tripScheduleId", schedule.getId());
        request.put("seatNumber", seat);
        request.put("passengerName", "Stop Tester");
        request.put("passengerPhone", PHONE);
        request.put("paymentMode", "PAY_ON_BOARD");
        if (boardingStopId != null) {
            request.put("boardingStopId", boardingStopId);
        }
        if (droppingStopId != null) {
            request.put("droppingStopId", droppingStopId);
        }
        return request;
    }

    private ResultActions book(Map<String, Object> request) throws Exception {
        return mockMvc.perform(post("/api/bookings")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
    }

    private ResultActions guestLock(Map<String, Object> request) throws Exception {
        return mockMvc.perform(post("/api/guest/bookings/locks").with(clientIp())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
    }

    private static RequestPostProcessor clientIp() {
        String ip = "10.40.0." + NEXT_IP.getAndIncrement();
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}
