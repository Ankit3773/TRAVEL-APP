package com.travel.travelapp.service;

import com.travel.travelapp.exception.TooManyRequestsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * In-memory sliding-window counter (we run one instance, so memory is enough).
 * Each key keeps the timestamps of its recent events; a call is allowed while the number of
 * timestamps inside every window is below that window's limit.
 * {@code ConcurrentHashMap.compute} makes check-and-record atomic per key, so parallel requests
 * cannot all slip under the limit together.
 *
 * <p>Used by AuthRateLimiter (login / OTP) and PublicEndpointRateLimiter (guest booking, PNR).
 */
public final class SlidingWindowLimiter {

    private final Clock clock;
    /** Longest window any caller uses; older timestamps are irrelevant to every limit. */
    private final Duration maxWindow;
    private final ConcurrentMap<String, Deque<Instant>> events = new ConcurrentHashMap<>();

    public SlidingWindowLimiter(Clock clock, Duration maxWindow) {
        this.clock = clock;
        this.maxWindow = maxWindow;
    }

    /** Records one event for {@code key}, or throws 429 (with Retry-After) if any limit is full. */
    public void acquire(String key, Limit... limits) {
        Instant now = clock.instant();
        long[] wait = {0};
        Limit[] blockedBy = {null};
        events.compute(key, (k, existing) -> {
            Deque<Instant> deque = existing != null ? existing : new ArrayDeque<>();
            prune(deque, now);
            for (Limit limit : limits) {
                long seconds = secondsUntilAllowed(deque, now, limit);
                if (seconds > wait[0]) {
                    wait[0] = seconds;
                    blockedBy[0] = limit;
                }
            }
            if (blockedBy[0] == null) {
                deque.addLast(now);
            }
            return deque.isEmpty() ? null : deque;
        });
        if (blockedBy[0] != null) {
            throw new TooManyRequestsException(blockedBy[0].message(), wait[0]);
        }
    }

    /** Gives back the most recent event for {@code key}. */
    public void releaseLast(String key) {
        events.computeIfPresent(key, (k, deque) -> {
            deque.pollLast();
            return deque.isEmpty() ? null : deque;
        });
    }

    public void clear(String key) {
        events.remove(key);
    }

    /** Drops expired timestamps so the map does not grow without bound. */
    public void sweep() {
        Instant now = clock.instant();
        for (String key : events.keySet()) {
            events.computeIfPresent(key, (k, deque) -> {
                prune(deque, now);
                return deque.isEmpty() ? null : deque;
            });
        }
    }

    /** 0 if another event fits in the window, otherwise the seconds until the oldest blocking one expires. */
    private static long secondsUntilAllowed(Deque<Instant> deque, Instant now, Limit limit) {
        Instant windowStart = now.minus(limit.window());
        int inWindow = 0;
        Instant oldestInWindow = null;
        // Timestamps are appended in order, so walk from the newest end.
        Iterator<Instant> newestFirst = deque.descendingIterator();
        while (newestFirst.hasNext()) {
            Instant at = newestFirst.next();
            if (!at.isAfter(windowStart)) {
                break;
            }
            inWindow++;
            if (inWindow == limit.max()) {
                oldestInWindow = at;
            }
        }
        if (inWindow < limit.max()) {
            return 0;
        }
        Duration remaining = Duration.between(now, oldestInWindow.plus(limit.window()));
        return Math.max(1, (remaining.toMillis() + 999) / 1000);
    }

    private void prune(Deque<Instant> deque, Instant now) {
        Instant cutoff = now.minus(maxWindow);
        while (!deque.isEmpty() && !deque.peekFirst().isAfter(cutoff)) {
            deque.pollFirst();
        }
    }

    public record Limit(int max, Duration window, String message) {
    }
}
