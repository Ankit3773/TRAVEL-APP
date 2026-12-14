package com.travel.travelapp.service;

import com.travel.travelapp.service.SlidingWindowLimiter.Limit;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Limits for the auth endpoints, counted by {@link SlidingWindowLimiter}.
 */
@Component
public class AuthRateLimiter {

    public static final Duration OTP_RESEND_COOLDOWN = Duration.ofSeconds(30);

    static final Limit OTP_REQUESTS_PER_IP =
            new Limit(20, Duration.ofHours(1), "Too many code requests from this network. Try again later.");
    static final Limit OTP_COOLDOWN_PER_DESTINATION =
            new Limit(1, OTP_RESEND_COOLDOWN, "Please wait before requesting another code");
    static final Limit OTP_REQUESTS_PER_DESTINATION =
            new Limit(5, Duration.ofHours(1), "Too many codes requested. Try again later.");
    static final Limit OTP_VERIFIES_PER_IP =
            new Limit(10, Duration.ofMinutes(1), "Too many attempts. Wait a minute and try again.");
    static final Limit LOGIN_ATTEMPTS =
            new Limit(5, Duration.ofMinutes(15), "Too many login attempts. Try again later.");

    /** Longest window above. */
    private static final Duration MAX_WINDOW = Duration.ofHours(1);

    private final SlidingWindowLimiter limiter;

    public AuthRateLimiter(Clock clock) {
        this.limiter = new SlidingWindowLimiter(clock, MAX_WINDOW);
    }

    public void acquireOtpRequestForIp(String ip) {
        limiter.acquire("otp-ip:" + ip, OTP_REQUESTS_PER_IP);
    }

    public void acquireOtpRequestForDestination(String destination) {
        limiter.acquire(destinationKey(destination), OTP_COOLDOWN_PER_DESTINATION, OTP_REQUESTS_PER_DESTINATION);
    }

    /** Gives back the destination quota when the code could not be sent, so the user can retry at once. */
    public void releaseOtpRequestForDestination(String destination) {
        limiter.releaseLast(destinationKey(destination));
    }

    public void acquireOtpVerifyForIp(String ip) {
        limiter.acquire("otp-verify-ip:" + ip, OTP_VERIFIES_PER_IP);
    }

    /**
     * Reserves one of the 5 password attempts per 15 min for this email+IP <em>before</em> the
     * password is checked. Reserving is atomic, so parallel guesses cannot all slip past a
     * separate "check, then record the failure" pair. Attempts are counted, not failures.
     */
    public void acquireLoginAttempt(String email, String ip) {
        limiter.acquire(loginKey(email, ip), LOGIN_ATTEMPTS);
    }

    /** A correct password frees the reserved attempts. */
    public void clearLoginAttempts(String email, String ip) {
        limiter.clear(loginKey(email, ip));
    }

    @Scheduled(fixedDelay = 600_000, initialDelay = 600_000)
    public void sweep() {
        limiter.sweep();
    }

    private static String destinationKey(String destination) {
        return "otp-dest:" + destination;
    }

    private static String loginKey(String email, String ip) {
        return "login:" + (email == null ? "" : email.trim().toLowerCase(Locale.ROOT)) + "|" + ip;
    }
}
