package com.travel.travelapp.repository;

import com.travel.travelapp.entity.TripScheduleStop;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TripScheduleStopRepository extends JpaRepository<TripScheduleStop, Long> {

    List<TripScheduleStop> findByTripScheduleIdOrderByStopAtAscIdAsc(Long tripScheduleId);

    boolean existsByTripScheduleId(Long tripScheduleId);
}
