package com.travel.travelapp.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;

@Getter
@Setter
@Entity
@Table(name = "trip_schedules")
public class TripSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "route_id", nullable = false)
    private Route route;

    @ManyToOne(optional = false)
    @JoinColumn(name = "bus_id", nullable = false)
    private Bus bus;

    @Column(nullable = false)
    private LocalDate travelDate;

    @Column(nullable = false)
    private LocalTime departureTime;

    @Column(nullable = false)
    private LocalTime arrivalTime;

    @Column(length = 120)
    private String boardingPoint;

    @Column(length = 160)
    private String boardingNotes;

    @Column(length = 120)
    private String droppingPoint;

    @Column(length = 160)
    private String droppingNotes;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal baseFare;

    @Column(nullable = false)
    private Boolean fareOverridden = false;

    @Column(nullable = false)
    @ColumnDefault("false")
    private Boolean arrivesNextDay = false;

    @Column(nullable = false)
    private Boolean active = true;

    @OneToMany(mappedBy = "tripSchedule")
    @JsonIgnore
    private List<SeatBooking> seatBookings;

    @OneToMany(mappedBy = "tripSchedule")
    @JsonIgnore
    private List<Booking> bookings;

    // Boarding and dropping points (ScheduleStopService). REMOVE cascades so deleting a schedule
    // deletes its stops; stops are otherwise written through TripScheduleStopRepository.
    @OneToMany(mappedBy = "tripSchedule", cascade = CascadeType.REMOVE)
    @JsonIgnore
    private List<TripScheduleStop> stops;
}
