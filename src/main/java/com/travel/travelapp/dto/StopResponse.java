package com.travel.travelapp.dto;

import com.travel.travelapp.entity.StopSource;
import com.travel.travelapp.entity.StopType;
import com.travel.travelapp.entity.TripScheduleStop;
import java.time.LocalDateTime;

/**
 * A boarding or dropping point as the customer sees it. {@code sample} is true for invented demo
 * stops (SampleStopData), so the page can label them as sample data.
 */
public record StopResponse(Long id, StopType type, String name, String landmark, LocalDateTime time, boolean sample) {

    public static StopResponse of(TripScheduleStop stop) {
        return stop == null
                ? null
                : new StopResponse(stop.getId(), stop.getStopType(), stop.getName(), stop.getLandmark(),
                        stop.getStopAt(), stop.getSource() == StopSource.SAMPLE);
    }
}
