package com.travel.travelapp.config;

import com.travel.travelapp.service.ScheduleStopService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * At startup, makes sure every upcoming trip has boarding and dropping points, including trips
 * created before stops existed. Runs even when the fleet seed is off (production).
 */
@Component
@RequiredArgsConstructor
public class ScheduleStopSeed implements ApplicationRunner {

    private final ScheduleStopService scheduleStopService;

    @Override
    public void run(ApplicationArguments args) {
        scheduleStopService.syncUpcomingStops();
    }
}
