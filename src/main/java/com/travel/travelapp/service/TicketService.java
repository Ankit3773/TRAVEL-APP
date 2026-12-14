package com.travel.travelapp.service;

import com.travel.travelapp.dto.RefundQuoteResponse;
import com.travel.travelapp.dto.StopResponse;
import com.travel.travelapp.dto.TicketResponse;
import com.travel.travelapp.entity.Booking;
import com.travel.travelapp.entity.BookingSeat;
import com.travel.travelapp.entity.BookingStatus;
import com.travel.travelapp.exception.ResourceNotFoundException;
import com.travel.travelapp.repository.BookingRepository;
import com.travel.travelapp.util.PhoneNumbers;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Find my ticket" and "Cancel ticket" without an account: the customer proves the booking is
 * theirs with its PNR and the mobile number it was booked with.
 *
 * <p>Wrong PNR, wrong phone, a malformed value and a booking that is not confirmed all produce
 * the same 404 and message, so the endpoint cannot be used to find out which PNRs exist.
 * There is no OTP: whoever knows both values can view and cancel (see README).
 */
@Service
@RequiredArgsConstructor
public class TicketService {

    static final String NOT_FOUND_MESSAGE = "No booking matches this PNR and mobile number";

    private final BookingRepository bookingRepository;
    private final CancellationService cancellationService;

    @Transactional(readOnly = true)
    public TicketResponse findTicket(String pnr, String phone) {
        return toTicket(loadTicket(pnr, phone));
    }

    /** Cancels through the same rules as an account cancel (CancellationService), recording the refund. */
    @Transactional
    public TicketResponse cancelTicket(String pnr, String phone) {
        Booking booking = loadTicket(pnr, phone);
        cancellationService.cancel(booking, null, false);
        return toTicket(booking);
    }

    /** What cancelling now would refund, so the page can say "You will get ₹X back" first. */
    @Transactional(readOnly = true)
    public RefundQuoteResponse quoteTicketCancellation(String pnr, String phone) {
        return cancellationService.quoteResponse(loadTicket(pnr, phone), false);
    }

    private Booking loadTicket(String rawPnr, String rawPhone) {
        String pnr = normalizePnr(rawPnr);
        Optional<String> phone = PhoneNumbers.normalizeIndianMobile(rawPhone);
        if (pnr == null || phone.isEmpty()) {
            throw notFound();
        }
        Booking booking = bookingRepository.findDetailedByPnr(pnr).orElseThrow(TicketService::notFound);
        // Compare normalized numbers: older bookings stored the phone exactly as it was typed.
        Optional<String> bookedPhone = PhoneNumbers.normalizeIndianMobile(booking.getPassengerPhone());
        if (!phone.equals(bookedPhone) || booking.getBookingStatus() == BookingStatus.LOCKED) {
            throw notFound();
        }
        return booking;
    }

    /** "nt7k qm2z ab" -> "NT7KQM2ZAB"; null unless it is the right length for a PNR. */
    private static String normalizePnr(String raw) {
        if (raw == null) {
            return null;
        }
        String pnr = raw.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        return pnr.length() == PnrGenerator.PREFIX.length() + PnrGenerator.RANDOM_LENGTH ? pnr : null;
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException(NOT_FOUND_MESSAGE);
    }

    private static TicketResponse toTicket(Booking booking) {
        List<TicketResponse.Passenger> passengers = booking.getBookingSeats().stream()
                .filter(seat -> Boolean.TRUE.equals(seat.getActive()))
                .sorted(Comparator.comparing(seat -> seat.getSeat().getSeatNumber()))
                .map(seat -> toPassenger(seat, booking))
                .toList();
        var schedule = booking.getTripSchedule();
        BookingStatus status = booking.getBookingStatus() == BookingStatus.CONFIRMED
                ? BookingStatus.BOOKED
                : booking.getBookingStatus();
        return new TicketResponse(
                booking.getPnr(),
                status,
                schedule.getRoute().getSource(),
                schedule.getRoute().getDestination(),
                schedule.getTravelDate(),
                schedule.getDepartureTime(),
                schedule.getArrivalTime(),
                schedule.getBoardingPoint(),
                schedule.getDroppingPoint(),
                StopResponse.of(booking.getBoardingStop()),
                StopResponse.of(booking.getDroppingStop()),
                schedule.getBus().getBusType().name(),
                passengers,
                booking.getAmount(),
                booking.getPaymentMode(),
                booking.getPaymentStatus(),
                booking.getBookedAt(),
                booking.getCancelledAt(),
                booking.getRefundAmount(),
                booking.getRefundPercent(),
                status == BookingStatus.BOOKED);
    }

    private static TicketResponse.Passenger toPassenger(BookingSeat seat, Booking booking) {
        // Seats booked before per-passenger details existed fall back to the booking's name.
        String name = seat.getPassengerName() != null ? seat.getPassengerName() : booking.getPassengerName();
        return new TicketResponse.Passenger(
                seat.getSeat().getSeatNumber(), name, seat.getPassengerAge(), seat.getPassengerGender());
    }
}
