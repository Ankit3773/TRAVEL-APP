package com.travel.travelapp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.travel.travelapp.exception.BadRequestException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class RefundCalculatorTest {

    private static final List<RefundSlab> DEFAULT_SLABS = RefundSlab.parseList("24:90,12:75,4:50,0:0");
    private static final LocalDateTime DEPARTURE = LocalDateTime.of(2026, 12, 20, 8, 0);
    private static final BigDecimal FARE = new BigDecimal("1000.00");

    private final RefundCalculator calculator = new RefundCalculator(Clock.systemUTC());

    /** Seconds before departure -> expected refund percent. Each boundary, one second each side. */
    static Stream<Arguments> boundaries() {
        long h = 3_600;
        return Stream.of(
                Arguments.of(24 * h + 1, 90),
                Arguments.of(24 * h, 90),      // exactly 24h: ">= 24h" slab
                Arguments.of(24 * h - 1, 75),
                Arguments.of(12 * h + 1, 75),
                Arguments.of(12 * h, 75),      // exactly 12h
                Arguments.of(12 * h - 1, 50),
                Arguments.of(4 * h + 1, 50),
                Arguments.of(4 * h, 50),       // exactly 4h
                Arguments.of(4 * h - 1, 0),
                Arguments.of(1, 0),            // one second before departure: allowed, nothing back
                Arguments.of(30 * 24 * h, 90));
    }

    @ParameterizedTest(name = "{0}s before departure -> {1}%")
    @MethodSource("boundaries")
    void picksTheSlabForTheTimeLeft(long secondsBefore, int expectedPercent) {
        RefundQuote quote = calculator.quote(FARE, DEPARTURE, DEPARTURE.minusSeconds(secondsBefore), DEFAULT_SLABS);

        assertThat(quote.refundPercent()).isEqualTo(expectedPercent);
        assertThat(quote.slab().refundPercent()).isEqualTo(expectedPercent);
        assertThat(quote.refundAmount()).isEqualByComparingTo(
                FARE.multiply(BigDecimal.valueOf(expectedPercent)).movePointLeft(2));
        assertThat(quote.refundAmount().scale()).isEqualTo(2);
    }

    @Test
    void exactlyAtDepartureIsRefused() {
        assertThatThrownBy(() -> calculator.quote(FARE, DEPARTURE, DEPARTURE, DEFAULT_SLABS))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(RefundCalculator.DEPARTED_MESSAGE);
    }

    @Test
    void afterDepartureIsRefused() {
        assertThatThrownBy(() -> calculator.quote(FARE, DEPARTURE, DEPARTURE.plusSeconds(1), DEFAULT_SLABS))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void roundsToPaiseHalfUp() {
        LocalDateTime twentyHoursBefore = DEPARTURE.minusHours(20); // 75%
        // 199.99 x 75% = 149.9925 -> 149.99
        assertThat(calculator.quote(new BigDecimal("199.99"), DEPARTURE, twentyHoursBefore, DEFAULT_SLABS)
                .refundAmount()).isEqualByComparingTo("149.99");
        // 333.33 x 75% = 249.9975 -> 250.00
        assertThat(calculator.quote(new BigDecimal("333.33"), DEPARTURE, twentyHoursBefore, DEFAULT_SLABS)
                .refundAmount()).isEqualTo(new BigDecimal("250.00"));
        // 0.05 x 50% = 0.025 -> 0.03 (HALF_EVEN would give 0.02)
        assertThat(calculator.quote(new BigDecimal("0.05"), DEPARTURE, DEPARTURE.minusHours(5), DEFAULT_SLABS)
                .refundAmount()).isEqualByComparingTo("0.03");
    }

    @Test
    void unpaidBookingGetsNothingBackButStillShowsTheSlab() {
        RefundQuote quote = calculator.quote(BigDecimal.ZERO, DEPARTURE, DEPARTURE.minusDays(2), DEFAULT_SLABS);
        assertThat(quote.refundAmount()).isEqualByComparingTo("0.00");
        assertThat(quote.refundPercent()).isEqualTo(90);
    }

    @Test
    void nowIsIndianWallClockTime() {
        // 2026-12-20T02:30Z is 08:00 in Asia/Kolkata (UTC+5:30).
        Clock clock = Clock.fixed(LocalDateTime.of(2026, 12, 20, 2, 30).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        assertThat(new RefundCalculator(clock).now()).isEqualTo(DEPARTURE);
    }

    @Test
    void slabListsAreValidated() {
        assertThat(RefundSlab.parseList(" 0:0 , 24:90,4:50,12:75"))
                .extracting(RefundSlab::minHoursBefore)
                .containsExactly(24, 12, 4, 0);
        assertThatThrownBy(() -> RefundSlab.parseList("24:90,12:75")).hasMessageContaining("0-hour");
        assertThatThrownBy(() -> RefundSlab.parseList("24:50,12:75,0:0")).hasMessageContaining("grow");
        assertThatThrownBy(() -> RefundSlab.parseList("24:90,24:80,0:0")).hasMessageContaining("Two slabs");
        assertThatThrownBy(() -> RefundSlab.parseList("24:120,0:0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RefundSlab.parseList("24-90,0:0")).hasMessageContaining("hours:percent");
    }
}
