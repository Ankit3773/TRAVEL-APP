package com.travel.travelapp.service;

import com.travel.travelapp.service.SlidingWindowLimiter.Limit;
import java.time.Clock;
import java.time.Duration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Per-IP limits for the endpoints anyone can call without logging in.
 *
 * <ul>
 *   <li>Ticket lookup, 10 per 10 min: a PNR has 2^40 values and a phone 4*10^9, so guessing is
 *       hopeless at this rate, while a real customer retyping a PNR is never blocked.</li>
 *   <li>Ticket cancel, 5 per hour: cancelling is destructive and rarely repeated.</li>
 *   <li>Guest seat locks, 10 per hour: stops one client holding every seat on a bus with
 *       unpaid 5-minute locks.</li>
 * </ul>
 *
 * Every attempt counts, successful or not, so a wrong guess costs the same as a right one.
 * The IP is {@code request.getRemoteAddr()}: in production Nginx sets X-Forwarded-For and
 * {@code server.forward-headers-strategy=framework} makes that the remote address.
 */
@Component
public class PublicEndpointRateLimiter {

    static final Limit TICKET_LOOKUPS_PER_IP =
            new Limit(10, Duration.ofMinutes(10), "Too many ticket searches. Try again in a few minutes.");
    static final Limit TICKET_CANCELS_PER_IP =
            new Limit(5, Duration.ofHours(1), "Too many cancellation attempts. Try again later.");
    static final Limit GUEST_LOCKS_PER_IP =
            new Limit(10, Duration.ofHours(1), "Too many seat holds from this network. Try again later.");

    private static final Duration MAX_WINDOW = Duration.ofHours(1);

    private final SlidingWindowLimiter limiter;

    public PublicEndpointRateLimiter(Clock clock) {
        this.limiter = new SlidingWindowLimiter(clock, MAX_WINDOW);
    }

    public void acquireTicketLookup(String ip) {
        limiter.acquire("ticket-lookup:" + ip, TICKET_LOOKUPS_PER_IP);
    }

    public void acquireTicketCancel(String ip) {
        limiter.acquire("ticket-cancel:" + ip, TICKET_CANCELS_PER_IP);
    }

    public void acquireGuestLock(String ip) {
        limiter.acquire("guest-lock:" + ip, GUEST_LOCKS_PER_IP);
    }

    @Scheduled(fixedDelay = 600_000, initialDelay = 600_000)
    public void sweep() {
        limiter.sweep();
    }
}
