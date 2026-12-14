package com.travel.travelapp.service;

import com.travel.travelapp.dto.RefundQuoteResponse;
import com.travel.travelapp.entity.AppUser;
import com.travel.travelapp.entity.Booking;
import com.travel.travelapp.entity.BookingStatus;
import com.travel.travelapp.entity.PaymentStatus;
import com.travel.travelapp.exception.BadRequestException;
import com.travel.travelapp.exception.ResourceNotFoundException;
import com.travel.travelapp.repository.BookingRepository;
import com.travel.travelapp.repository.TripScheduleRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cancels a confirmed booking and records its refund. Used by the account cancel
 * (BookingService.cancelBooking) and the PNR + phone cancel (TicketService.cancelTicket), so
 * both follow exactly the same rules.
 *
 * <p>Concurrency: it first takes the same PESSIMISTIC_WRITE lock on the trip_schedules row that
 * every seat sale takes, then re-reads the booking. So two cancels of one booking run one after
 * the other and the second sees CANCELLED (no second refund), and a cancel and a new booking for
 * the freed seat cannot interleave.
 */
@Service
@RequiredArgsConstructor
public class CancellationService {

    static final String ALREADY_CANCELLED_MESSAGE = "Booking already cancelled";
    static final String NOT_CONFIRMED_MESSAGE = "Only confirmed bookings can be cancelled";

    /** An operator (admin) cancelling a trip refunds everything. */
    private static final List<RefundSlab> OPERATOR_SLABS = List.of(new RefundSlab(0, 100));

    private final BookingRepository bookingRepository;
    private final TripScheduleRepository tripScheduleRepository;
    private final CancellationPolicyService policyService;
    private final RefundCalculator refundCalculator;
    private final BookingCutoffPolicy bookingCutoff;
    private final EntityManager entityManager;

    /** What cancelling now would return, without changing anything. */
    @Transactional(readOnly = true)
    public RefundQuote quote(Booking booking, boolean byOperator) {
        ensureCancellable(booking);
        return quoteAt(booking, byOperator, refundCalculator.now());
    }

    /** {@link #quote} as the API answer, with the amount paid and the times it was based on. */
    @Transactional(readOnly = true)
    public RefundQuoteResponse quoteResponse(Booking booking, boolean byOperator) {
        LocalDateTime now = refundCalculator.now();
        ensureCancellable(booking);
        RefundQuote quote = quoteAt(booking, byOperator, now);
        return new RefundQuoteResponse(
                amountPaid(booking),
                quote.refundAmount(),
                quote.refundPercent(),
                quote.slab().minHoursBefore(),
                bookingCutoff.departureAt(booking.getTripSchedule()),
                now);
    }

    /**
     * Cancels {@code booking}, stores the refund on it and frees its seats (a CANCELLED booking no
     * longer blocks seats). {@code cancelledBy} is null for a PNR + phone cancel.
     *
     * @throws BadRequestException if already cancelled, not confirmed, or the bus has departed
     */
    @Transactional
    public RefundQuote cancel(Booking booking, AppUser cancelledBy, boolean byOperator) {
        tripScheduleRepository.findByIdForUpdate(booking.getTripSchedule().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Schedule not found"));
        // The caller loaded the booking before the lock; another cancel may have committed since.
        entityManager.refresh(booking);
        ensureCancellable(booking);

        LocalDateTime now = refundCalculator.now();
        RefundQuote quote = quoteAt(booking, byOperator, now);

        booking.setBookingStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(now);
        booking.setCancelledByUser(cancelledBy);
        booking.setRefundAmount(quote.refundAmount());
        booking.setRefundPercent(quote.refundPercent());
        booking.setRefundSlabMinHours(quote.slab().minHoursBefore());
        bookingRepository.save(booking);
        return quote;
    }

    private RefundQuote quoteAt(Booking booking, boolean byOperator, LocalDateTime now) {
        List<RefundSlab> slabs = byOperator
                ? OPERATOR_SLABS
                : policyService.slabsFor(booking.getTripSchedule().getRoute());
        return refundCalculator.quote(
                amountPaid(booking), bookingCutoff.departureAt(booking.getTripSchedule()), now, slabs);
    }

    /** Only money actually received comes back; pay-on-board bookings have paid nothing yet. */
    private static BigDecimal amountPaid(Booking booking) {
        return booking.getPaymentStatus() == PaymentStatus.PAID ? booking.getAmount() : BigDecimal.ZERO;
    }

    private static void ensureCancellable(Booking booking) {
        if (booking.getBookingStatus() == BookingStatus.CANCELLED) {
            throw new BadRequestException(ALREADY_CANCELLED_MESSAGE);
        }
        if (booking.getBookingStatus() == BookingStatus.LOCKED) {
            throw new BadRequestException(NOT_CONFIRMED_MESSAGE);
        }
    }
}
