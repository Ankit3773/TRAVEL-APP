package com.travel.travelapp.entity;

/**
 * Where a stop row came from. GENERATED rows mirror the schedule's own boardingPoint /
 * droppingPoint text and are kept in step with it; SAMPLE rows are invented demo data
 * (SampleStopData) and can be removed with one DELETE ... WHERE source = 'SAMPLE'.
 */
public enum StopSource {
    GENERATED,
    SAMPLE
}
