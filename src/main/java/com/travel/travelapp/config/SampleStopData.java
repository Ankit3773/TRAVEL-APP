package com.travel.travelapp.config;

import java.util.List;

/**
 * =====================================================================================
 *  SAMPLE DATA - invented for demos and tests. These are NOT Narayan Travels' real
 *  boarding or dropping points and must not be shown to customers as operator data.
 * =====================================================================================
 *
 * <p>Used only when app.seed.sample-stops.enabled=true (off by default, so production shows
 * just the one boarding and one dropping point taken from each schedule). Rows created from
 * this class are saved with source = SAMPLE, so they can be found and deleted in one query.
 *
 * <p>The Patna stops are well-known central pickup areas; every other city gets two generic
 * stops. Minutes are counted from departure (boarding) or back from arrival (dropping).
 */
public final class SampleStopData {

    /** One sample stop: name, landmark, and minutes after departure / before arrival. */
    public record SampleStop(String name, String landmark, int minutes) {
    }

    private static final String PATNA = "Patna";

    private static final List<SampleStop> PATNA_BOARDING = List.of(
            new SampleStop("Gandhi Maidan (Gate 2)", "Sample stop - opposite Biscomaun Bhawan", 0),
            new SampleStop("Patna Junction", "Sample stop - Mahavir Mandir side", 15),
            new SampleStop("Mithapur Bus Stand", "Sample stop - main gate", 30));

    private static final List<SampleStop> PATNA_DROPPING = List.of(
            new SampleStop("Mithapur Bus Stand", "Sample stop - main gate", 30),
            new SampleStop("Patna Junction", "Sample stop - Mahavir Mandir side", 15),
            new SampleStop("Gandhi Maidan (Gate 2)", "Sample stop - opposite Biscomaun Bhawan", 0));

    private SampleStopData() {
    }

    /** Sample boarding points for a trip leaving {@code city}, earliest first. */
    public static List<SampleStop> boardingIn(String city) {
        if (PATNA.equalsIgnoreCase(city)) {
            return PATNA_BOARDING;
        }
        return List.of(
                new SampleStop(city + " Bus Stand", "Sample stop - main entrance", 0),
                new SampleStop(city + " Main Chowk", "Sample stop - town centre", 10));
    }

    /** Sample dropping points for a trip arriving in {@code city}; minutes before arrival. */
    public static List<SampleStop> droppingIn(String city) {
        if (PATNA.equalsIgnoreCase(city)) {
            return PATNA_DROPPING;
        }
        return List.of(
                new SampleStop(city + " Main Chowk", "Sample stop - town centre", 10),
                new SampleStop(city + " Bus Stand", "Sample stop - main entrance", 0));
    }
}
