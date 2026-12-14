package com.travel.travelapp.dto;

import com.travel.travelapp.entity.BookingStatus;
import com.travel.travelapp.entity.Gender;
import com.travel.travelapp.entity.PaymentMode;
import com.travel.travelapp.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * What anyone holding the PNR and mobile number may see. Deliberately smaller than
 * BookingResponse: no internal ids, payment session or gateway references.
 */
public record TicketResponse(
        String pnr,
        BookingStatus bookingStatus,
        String source,
        String destination,
        LocalDate travelDate,
        LocalTime departureTime,
        LocalTime arrivalTime,
        String boardingPoint,
        String droppingPoint,
        StopResponse boardingStop,
        StopResponse droppingStop,
        String busType,
        List<Passenger> passengers,
        BigDecimal amount,
        PaymentMode paymentMode,
        PaymentStatus paymentStatus,
        LocalDateTime bookedAt,
        LocalDateTime cancelledAt,
        BigDecimal refundAmount,
        Integer refundPercent,
        boolean cancellable) {

    public record Passenger(Integer seatNumber, String name, Integer age, Gender gender) {
    }
}
