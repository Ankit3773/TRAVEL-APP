package com.travel.travelapp.dto;

import com.travel.travelapp.entity.StopType;
import com.travel.travelapp.entity.TripScheduleStop;
import java.time.LocalDateTime;

/** A boarding or dropping point as the customer sees it. */
public record StopResponse(Long id, StopType type, String name, String landmark, LocalDateTime time) {

    public static StopResponse of(TripScheduleStop stop) {
        return stop == null
                ? null
                : new StopResponse(stop.getId(), stop.getStopType(), stop.getName(), stop.getLandmark(), stop.getStopAt());
    }
}
