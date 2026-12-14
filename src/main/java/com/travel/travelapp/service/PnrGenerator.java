package com.travel.travelapp.service;

import java.security.SecureRandom;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Human-readable booking references: "NT" + 8 characters, e.g. NT7KQ4MZ2A.
 *
 * <p>The alphabet leaves out 0/O and 1/I, which are easy to misread on a phone screen or over
 * a call. 32 characters ^ 8 positions = 2^40, about 1.1 trillion PNRs, and SecureRandom makes
 * them unpredictable, so a PNR cannot be worked out from another one.
 */
@Component
public class PnrGenerator {

    static final String PREFIX = "NT";
    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int RANDOM_LENGTH = 8;
    static final int MAX_ATTEMPTS = 5;

    private final RandomGenerator random;

    @Autowired
    public PnrGenerator() {
        this(new SecureRandom());
    }

    /** For tests: a predictable source of randomness. */
    PnrGenerator(RandomGenerator random) {
        this.random = random;
    }

    /** One candidate PNR; may already be taken. */
    public String next() {
        StringBuilder pnr = new StringBuilder(PREFIX.length() + RANDOM_LENGTH).append(PREFIX);
        for (int i = 0; i < RANDOM_LENGTH; i++) {
            pnr.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return pnr.toString();
    }

    /**
     * A PNR for which {@code isTaken} is false, trying up to {@link #MAX_ATTEMPTS} candidates.
     * The unique constraint on bookings.pnr is the final guard: two transactions could still pick
     * the same unused value at the same moment, and then the second insert fails.
     */
    public String generateUnique(Predicate<String> isTaken) {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            String candidate = next();
            if (!isTaken.test(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not find a free PNR after " + MAX_ATTEMPTS + " attempts");
    }
}
