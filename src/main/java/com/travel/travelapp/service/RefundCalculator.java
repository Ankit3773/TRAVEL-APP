package com.travel.travelapp.service;

import com.travel.travelapp.exception.BadRequestException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Turns "amount paid, departure time, cancellation time, policy" into a refund.
 *
 * <ul>
 *   <li>Time: departures are stored as Indian wall-clock time (no zone), so "now" is the injected
 *       Clock converted to Asia/Kolkata. Tests swap the Clock to stand at any moment.</li>
 *   <li>Slab: the first slab, highest hours first, whose threshold the time left before departure
 *       reaches. Compared in whole seconds, so 23h59m59s is below the 24h slab.</li>
 *   <li>Money: BigDecimal throughout; amount x percent / 100, rounded to paise (scale 2)
 *       HALF_UP, so 0.025 becomes 0.03. Never double, which cannot hold 0.1 exactly.</li>
 *   <li>At or after departure there is no slab: the cancellation is refused.</li>
 * </ul>
 */
@Component
public class RefundCalculator {

    public static final ZoneId SERVICE_ZONE = BookingCutoffPolicy.SERVICE_ZONE;
    static final String DEPARTED_MESSAGE = "This bus has already departed, so the booking can no longer be cancelled";

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final long SECONDS_PER_HOUR = 3_600;

    private final Clock clock;

    public RefundCalculator(Clock clock) {
        this.clock = clock;
    }

    /** Current Indian local time from the shared Clock. */
    public LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), SERVICE_ZONE);
    }

    /**
     * @param amountPaid money actually received (zero for an unpaid pay-on-board booking)
     * @param slabs      highest minHoursBefore first, ending with a 0-hour slab (RefundSlab.validated)
     * @throws BadRequestException at or after departure
     */
    public RefundQuote quote(
            BigDecimal amountPaid, LocalDateTime departure, LocalDateTime cancelledAt, List<RefundSlab> slabs) {
        long secondsBeforeDeparture = Duration.between(cancelledAt, departure).getSeconds();
        if (secondsBeforeDeparture <= 0) {
            throw new BadRequestException(DEPARTED_MESSAGE);
        }
        RefundSlab slab = slabs.stream()
                .filter(candidate -> secondsBeforeDeparture >= candidate.minHoursBefore() * SECONDS_PER_HOUR)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Cancellation policy has no 0-hour slab"));

        BigDecimal paid = amountPaid == null ? BigDecimal.ZERO : amountPaid;
        BigDecimal refund = paid
                .multiply(BigDecimal.valueOf(slab.refundPercent()))
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);
        return new RefundQuote(refund, slab.refundPercent(), slab);
    }
}
