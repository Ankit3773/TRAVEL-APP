package com.travel.travelapp.repository;

import com.travel.travelapp.entity.TripSchedule;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TripScheduleRepository extends JpaRepository<TripSchedule, Long> {

    /** Active trips on {@code fromDate} or later (used to keep their boarding/dropping points in step). */
    List<TripSchedule> findByActiveTrueAndTravelDateGreaterThanEqual(LocalDate fromDate);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select ts from TripSchedule ts where ts.id = :id")
    Optional<TripSchedule> findByIdForUpdate(Long id);

    List<TripSchedule> findByActiveTrue();

    List<TripSchedule> findAllByOrderByTravelDateAscDepartureTimeAsc();

    List<TripSchedule> findByTravelDateAndActiveTrue(LocalDate travelDate);

    List<TripSchedule> findByTravelDateAndRouteSourceIgnoreCaseAndRouteDestinationIgnoreCaseAndActiveTrue(
            LocalDate travelDate,
            String source,
            String destination);

    List<TripSchedule> findByActiveTrueAndTravelDateGreaterThanEqualOrderByTravelDateAscDepartureTimeAsc(
            LocalDate fromDate);

    List<TripSchedule> findByActiveTrueAndTravelDateGreaterThanEqualAndRouteSourceIgnoreCaseAndRouteDestinationIgnoreCaseOrderByTravelDateAscDepartureTimeAsc(
            LocalDate fromDate,
            String source,
            String destination);

    // Flexible search: every filter is optional and applied independently, so
    // From-only, To-only, date-only, or any combination narrows correctly.
    // Pass exactDate to match one day, or minDate to list everything from a day onward.
    // maxDate caps the window (e.g. the 7-day booking horizon); pass null for no cap.
    @Query("""
            select ts from TripSchedule ts
            where ts.active = true
              and (:exactDate is null or ts.travelDate = :exactDate)
              and (:minDate is null or ts.travelDate >= :minDate)
              and (:maxDate is null or ts.travelDate <= :maxDate)
              and (:source is null or lower(ts.route.source) = lower(:source))
              and (:destination is null or lower(ts.route.destination) = lower(:destination))
            order by ts.travelDate asc, ts.departureTime asc
            """)
    List<TripSchedule> search(LocalDate exactDate, LocalDate minDate, LocalDate maxDate, String source, String destination);

    List<TripSchedule> findByBusIdAndActiveTrue(Long busId);

    List<TripSchedule> findByRouteIdAndActiveTrue(Long routeId);

    List<TripSchedule> findAllByBusIdAndTravelDateAndRouteIdAndDepartureTimeOrderByIdAsc(
            Long busId, LocalDate travelDate, Long routeId, LocalTime departureTime);

    List<TripSchedule> findAllByBusIdAndTravelDateAndRouteIdOrderByDepartureTimeAsc(
            Long busId, LocalDate travelDate, Long routeId);

    boolean existsByBusIdAndTravelDateAndRouteIdAndDepartureTime(
            Long busId, LocalDate travelDate, Long routeId, LocalTime departureTime);

    @Query("select ts from TripSchedule ts where ts.bus.id = :busId and ts.travelDate = :travelDate and ts.active = true and (:excludeId is null or ts.id <> :excludeId)")
    List<TripSchedule> findActiveByBusAndDate(Long busId, LocalDate travelDate, Long excludeId);

    long countByActiveTrue();

    long countByTravelDateGreaterThanEqualAndActiveTrue(LocalDate date);

    @Query("select coalesce(sum(ts.bus.totalSeats), 0) from TripSchedule ts where ts.active = true")
    Long sumSeatCapacityForActiveSchedules();
}
