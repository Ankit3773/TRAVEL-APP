package com.travel.travelapp.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One rule of a cancellation policy: cancelled at least {@code minHoursBefore} hours before
 * departure gives {@code refundPercent}% back. A plain value, so RefundCalculator does not depend
 * on JPA entities.
 */
public record RefundSlab(int minHoursBefore, int refundPercent) {

    public RefundSlab {
        if (minHoursBefore < 0) {
            throw new IllegalArgumentException("minHoursBefore must be >= 0");
        }
        if (refundPercent < 0 || refundPercent > 100) {
            throw new IllegalArgumentException("refundPercent must be between 0 and 100");
        }
    }

    /**
     * Parses "24:90,12:75,4:50,0:0" (hours:percent) and checks the list is a usable policy:
     * no duplicate hours, a 0-hour slab so every moment before departure is covered, and the
     * refund never grows as departure gets closer. Returned highest hours first.
     */
    public static List<RefundSlab> parseList(String spec) {
        if (spec == null || spec.isBlank()) {
            throw new IllegalArgumentException("Cancellation slabs are empty");
        }
        List<RefundSlab> slabs = new ArrayList<>();
        for (String part : spec.split(",")) {
            String[] hoursAndPercent = part.trim().split(":");
            if (hoursAndPercent.length != 2) {
                throw new IllegalArgumentException("Bad slab '" + part.trim() + "', expected hours:percent");
            }
            slabs.add(new RefundSlab(
                    Integer.parseInt(hoursAndPercent[0].trim()),
                    Integer.parseInt(hoursAndPercent[1].trim())));
        }
        return validated(slabs);
    }

    /** Sorts highest hours first and applies the checks described on {@link #parseList}. */
    public static List<RefundSlab> validated(List<RefundSlab> slabs) {
        List<RefundSlab> sorted = new ArrayList<>(slabs);
        sorted.sort(Comparator.comparingInt(RefundSlab::minHoursBefore).reversed());
        Set<Integer> hours = new HashSet<>();
        for (int i = 0; i < sorted.size(); i++) {
            RefundSlab slab = sorted.get(i);
            if (!hours.add(slab.minHoursBefore())) {
                throw new IllegalArgumentException("Two slabs for " + slab.minHoursBefore() + " hours");
            }
            if (i > 0 && slab.refundPercent() > sorted.get(i - 1).refundPercent()) {
                throw new IllegalArgumentException("Refund must not grow closer to departure");
            }
        }
        if (sorted.isEmpty() || sorted.get(sorted.size() - 1).minHoursBefore() != 0) {
            throw new IllegalArgumentException("A 0-hour slab is required so every time before departure is covered");
        }
        return List.copyOf(sorted);
    }
}
