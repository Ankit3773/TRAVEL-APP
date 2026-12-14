package com.travel.travelapp.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * One boarding or dropping point of one trip, with the time the bus is there. A schedule has
 * several of each; a booking stores the one the passenger chose.
 *
 * <p>{@code stopAt} is a full date-time (Indian local time, like the trip) rather than a time of
 * day, so a drop after midnight on an overnight trip still sorts and displays correctly.
 */
@Getter
@Setter
@Entity
@Table(
        name = "trip_schedule_stops",
        indexes = @Index(name = "idx_trip_schedule_stops_schedule", columnList = "trip_schedule_id, stop_type, stop_at"))
public class TripScheduleStop {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trip_schedule_id", nullable = false)
    @JsonIgnore
    private TripSchedule tripSchedule;

    @Enumerated(EnumType.STRING)
    @Column(name = "stop_type", nullable = false, length = 10)
    private StopType stopType;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 160)
    private String landmark;

    @Column(name = "stop_at", nullable = false)
    private LocalDateTime stopAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private StopSource source;
}
