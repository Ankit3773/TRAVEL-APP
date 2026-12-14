package com.travel.travelapp.controller;

import com.travel.travelapp.dto.ScheduleStopsResponse;
import com.travel.travelapp.service.ScheduleStopService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public: the boarding and dropping points to choose from after picking seats. */
@RestController
@RequestMapping("/api/schedules")
@RequiredArgsConstructor
@Tag(name = "Boarding and dropping points")
public class ScheduleStopController {

    private final ScheduleStopService scheduleStopService;

    @GetMapping("/{scheduleId}/stops")
    public ScheduleStopsResponse stops(@PathVariable Long scheduleId) {
        return scheduleStopService.stopsFor(scheduleId);
    }
}
