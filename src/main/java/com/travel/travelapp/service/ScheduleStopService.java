package com.travel.travelapp.service;

import com.travel.travelapp.config.SampleStopData;
import com.travel.travelapp.config.SampleStopData.SampleStop;
import com.travel.travelapp.dto.ScheduleStopsResponse;
import com.travel.travelapp.dto.StopResponse;
import com.travel.travelapp.entity.StopSource;
import com.travel.travelapp.entity.StopType;
import com.travel.travelapp.entity.TripSchedule;
import com.travel.travelapp.entity.TripScheduleStop;
import com.travel.travelapp.exception.BadRequestException;
import com.travel.travelapp.exception.ResourceNotFoundException;
import com.travel.travelapp.repository.TripScheduleRepository;
import com.travel.travelapp.repository.TripScheduleStopRepository;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Boarding and dropping points of each trip.
 *
 * <ul>
 *   <li>{@link #ensureStops}: every schedule gets stops when it is created or changed (fleet
 *       seed, admin create / update / bulk create) and at startup for future trips that have
 *       none. Without sample data that is one GENERATED boarding and dropping point built from
 *       the schedule's own boardingPoint / droppingPoint text.</li>
 *   <li>{@link #resolveChosenStops}: the server-side check that the stops a customer picked
 *       belong to that trip and have the right type.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduleStopService {

    static final String CHOOSE_BOARDING_MESSAGE = "Choose a boarding point";
    static final String CHOOSE_DROPPING_MESSAGE = "Choose a dropping point";
    static final String WRONG_BOARDING_MESSAGE = "Choose a boarding point from this bus's list";
    static final String WRONG_DROPPING_MESSAGE = "Choose a dropping point from this bus's list";

    private final TripScheduleStopRepository stopRepository;
    private final TripScheduleRepository tripScheduleRepository;
    private final BookingCutoffPolicy bookingCutoff;

    @Value("${app.seed.sample-stops.enabled:false}")
    private boolean sampleStopsEnabled;

    /** The two lists for one trip, each in time order. */
    @Transactional(readOnly = true)
    public ScheduleStopsResponse stopsFor(Long scheduleId) {
        if (!tripScheduleRepository.existsById(scheduleId)) {
            throw new ResourceNotFoundException("Schedule not found");
        }
        List<TripScheduleStop> stops = stopRepository.findByTripScheduleIdOrderByStopAtAscIdAsc(scheduleId);
        return new ScheduleStopsResponse(
                scheduleId,
                stops.stream().filter(s -> s.getStopType() == StopType.BOARDING).map(StopResponse::of).toList(),
                stops.stream().filter(s -> s.getStopType() == StopType.DROPPING).map(StopResponse::of).toList());
    }

    /** The stops a customer picked, after checking them. Both null for a trip without stops. */
    public record ChosenStops(TripScheduleStop boarding, TripScheduleStop dropping) {
    }

    /**
     * Checks the customer's choice against this trip. A trip with stops needs one of each, and a
     * stop id from another trip (or a dropping point sent as boarding) is refused. A trip without
     * any stops keeps the old behaviour: nothing to choose, both ids must be left out.
     */
    @Transactional(readOnly = true)
    public ChosenStops resolveChosenStops(TripSchedule schedule, Long boardingStopId, Long droppingStopId) {
        if (!stopRepository.existsByTripScheduleId(schedule.getId())) {
            if (boardingStopId != null || droppingStopId != null) {
                throw new BadRequestException(WRONG_BOARDING_MESSAGE);
            }
            return new ChosenStops(null, null);
        }
        if (boardingStopId == null) {
            throw new BadRequestException(CHOOSE_BOARDING_MESSAGE);
        }
        if (droppingStopId == null) {
            throw new BadRequestException(CHOOSE_DROPPING_MESSAGE);
        }
        return new ChosenStops(
                requireStop(schedule, boardingStopId, StopType.BOARDING, WRONG_BOARDING_MESSAGE),
                requireStop(schedule, droppingStopId, StopType.DROPPING, WRONG_DROPPING_MESSAGE));
    }

    private TripScheduleStop requireStop(TripSchedule schedule, Long stopId, StopType type, String message) {
        TripScheduleStop stop = stopRepository.findById(stopId).orElseThrow(() -> new BadRequestException(message));
        if (!stop.getTripSchedule().getId().equals(schedule.getId()) || stop.getStopType() != type) {
            throw new BadRequestException(message);
        }
        return stop;
    }

    /**
     * Makes sure {@code schedule} (already saved) has stops. None yet: create sample stops if
     * enabled, else one GENERATED pair. Only GENERATED stops: refresh them from the schedule's
     * text and times (an admin may have edited them). Sample stops are left alone.
     */
    @Transactional
    public void ensureStops(TripSchedule schedule) {
        List<TripScheduleStop> stops = stopRepository.findByTripScheduleIdOrderByStopAtAscIdAsc(schedule.getId());
        if (stops.isEmpty()) {
            if (sampleStopsEnabled) {
                createSampleStops(schedule);
            } else {
                createGeneratedStops(schedule);
            }
            return;
        }
        if (stops.stream().allMatch(stop -> stop.getSource() == StopSource.GENERATED)) {
            for (TripScheduleStop stop : stops) {
                fillGenerated(stop, schedule);
            }
            stopRepository.saveAll(stops);
        }
    }

    /**
     * Runs {@link #ensureStops} for every active trip from today on: gives stops to trips created
     * before this feature and keeps GENERATED stops in step with edited schedules. Idempotent.
     */
    @Transactional
    public void syncUpcomingStops() {
        List<TripSchedule> upcoming = tripScheduleRepository.findByActiveTrueAndTravelDateGreaterThanEqual(
                bookingCutoff.now().toLocalDate());
        upcoming.forEach(this::ensureStops);
        log.info("Boarding/dropping points checked for {} upcoming trips (sample stops {})",
                upcoming.size(), sampleStopsEnabled ? "ON" : "off");
    }

    private void createGeneratedStops(TripSchedule schedule) {
        for (StopType type : StopType.values()) {
            TripScheduleStop stop = new TripScheduleStop();
            stop.setTripSchedule(schedule);
            stop.setStopType(type);
            stop.setSource(StopSource.GENERATED);
            fillGenerated(stop, schedule);
            stopRepository.save(stop);
        }
    }

    private void fillGenerated(TripScheduleStop stop, TripSchedule schedule) {
        boolean boarding = stop.getStopType() == StopType.BOARDING;
        String fallback = boarding
                ? schedule.getRoute().getSource() + " Main Boarding Point"
                : schedule.getRoute().getDestination() + " Main Drop Point";
        String name = boarding ? schedule.getBoardingPoint() : schedule.getDroppingPoint();
        stop.setName(name == null || name.isBlank() ? fallback : name.trim());
        stop.setLandmark(boarding ? schedule.getBoardingNotes() : schedule.getDroppingNotes());
        stop.setStopAt(boarding ? departureAt(schedule) : arrivalAt(schedule));
    }

    private void createSampleStops(TripSchedule schedule) {
        LocalDateTime departure = departureAt(schedule);
        LocalDateTime arrival = arrivalAt(schedule);
        for (SampleStop sample : SampleStopData.boardingIn(schedule.getRoute().getSource())) {
            stopRepository.save(sampleStop(schedule, StopType.BOARDING, sample, departure.plusMinutes(sample.minutes())));
        }
        for (SampleStop sample : SampleStopData.droppingIn(schedule.getRoute().getDestination())) {
            stopRepository.save(sampleStop(schedule, StopType.DROPPING, sample, arrival.minusMinutes(sample.minutes())));
        }
    }

    private static TripScheduleStop sampleStop(TripSchedule schedule, StopType type, SampleStop sample, LocalDateTime at) {
        TripScheduleStop stop = new TripScheduleStop();
        stop.setTripSchedule(schedule);
        stop.setStopType(type);
        stop.setName(sample.name());
        stop.setLandmark(sample.landmark());
        stop.setStopAt(at);
        stop.setSource(StopSource.SAMPLE);
        return stop;
    }

    private LocalDateTime departureAt(TripSchedule schedule) {
        return bookingCutoff.departureAt(schedule);
    }

    /** Arrival is the next day when the schedule says so, or when it is earlier than departure. */
    private static LocalDateTime arrivalAt(TripSchedule schedule) {
        boolean nextDay = Boolean.TRUE.equals(schedule.getArrivesNextDay())
                || schedule.getArrivalTime().isBefore(schedule.getDepartureTime());
        return LocalDateTime.of(schedule.getTravelDate().plusDays(nextDay ? 1 : 0), schedule.getArrivalTime());
    }
}
