package com.travel.travelapp.dto;

import java.util.List;

/** The two lists for the "Boarding & dropping" step, each in time order. */
public record ScheduleStopsResponse(Long scheduleId, List<StopResponse> boarding, List<StopResponse> dropping) {
}
