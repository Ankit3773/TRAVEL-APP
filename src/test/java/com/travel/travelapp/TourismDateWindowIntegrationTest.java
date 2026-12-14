package com.travel.travelapp;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.travel.travelapp.service.BookingCutoffPolicy;
import com.travel.travelapp.support.MutableClock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Tourism charters are bookable from today to today + 44 (45 days), judged in Indian time;
 * marriage inquiries can't name a past wedding date.
 * The clock is pinned to 01:00 IST on 14 Dec 2026, which is still 13 Dec in UTC.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:tourismwindow;DB_CLOSE_DELAY=-1;MODE=PostgreSQL")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TourismDateWindowIntegrationTest.TestBeans.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class TourismDateWindowIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);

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

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void pinClock() {
        clock.set(LocalDateTime.of(TODAY, java.time.LocalTime.of(1, 0))
                .atZone(BookingCutoffPolicy.SERVICE_ZONE).toInstant());
    }

    @Test
    void pastTravelDateIsRejected() throws Exception {
        submitTourism(TODAY.minusDays(1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Travel date cannot be in the past."));
        submitTourism(LocalDate.of(2026, 12, 1))
                .andExpect(status().isBadRequest());
    }

    @Test
    void todayInIndiaIsAccepted() throws Exception {
        submitTourism(TODAY).andExpect(status().isCreated());
    }

    @Test
    void lastDayOfWindowIsAccepted() throws Exception {
        submitTourism(TODAY.plusDays(44)).andExpect(status().isCreated());
    }

    @Test
    void dateBeyondWindowIsRejected() throws Exception {
        submitTourism(TODAY.plusDays(45))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Tourism trips can be booked up to 45 days ahead (last date: 27 Jan 2027)."));
    }

    @Test
    void pastWeddingDateIsRejected() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("contactName", "Test Family");
        body.put("contactPhone", "9876543210");
        body.put("pickupLocation", "Patna");
        body.put("dropLocation", "Gaya");
        body.put("distanceKm", 100);
        body.put("weddingDate", "2026-12-01");
        mockMvc.perform(post("/api/marriage/inquiries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Wedding date cannot be in the past."));
    }

    private ResultActions submitTourism(LocalDate travelDate) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("contactName", "Test Traveller");
        body.put("contactPhone", "9876543210");
        body.put("circuit", "Pawapuri");
        body.put("travelDate", travelDate.toString());
        body.put("groupSize", 4);
        return mockMvc.perform(post("/api/tourism/inquiries")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }
}
