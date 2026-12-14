package com.travel.travelapp.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(
        name = "bookings",
        uniqueConstraints = @UniqueConstraint(name = "uk_bookings_pnr", columnNames = "pnr"))
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "trip_schedule_id", nullable = false)
    @JsonIgnore
    private TripSchedule tripSchedule;

    // Null for a guest booking (no account). BookingSchemaConfig drops the old NOT NULL.
    @ManyToOne
    @JoinColumn(name = "booked_by_user_id")
    @JsonIgnore
    private AppUser bookedByUser;

    // Customer-facing reference (PnrGenerator), set when the booking is confirmed. Null while a
    // seat is only locked and on bookings made before PNRs existed. Unique; NULLs never clash.
    @Column(name = "pnr", length = 10)
    private String pnr;

    // Where the passenger gets on and off; both belong to tripSchedule (checked by
    // ScheduleStopService). Null on bookings made before stops existed.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "boarding_stop_id")
    private TripScheduleStop boardingStop;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "dropping_stop_id")
    private TripScheduleStop droppingStop;

    @Column(nullable = false, length = 80)
    private String passengerName;

    @Column(nullable = false, length = 15)
    private String passengerPhone;

    // Optional email a guest leaves for the ticket.
    @Column(name = "contact_email", length = 120)
    private String contactEmail;

    // SHA-256 of the guest booking token while the guest's seat lock is open; cleared on confirmation.
    @Column(name = "guest_token_hash", length = 64)
    @JsonIgnore
    private String guestTokenHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMode paymentMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", length = 20)
    private PaymentStatus paymentStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_gateway", length = 20)
    private PaymentGateway paymentGateway;

    @Column(name = "payment_session_id", length = 100)
    private String paymentSessionId;

    @Column(name = "payment_reference", length = 120)
    private String paymentReference;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private LocalDateTime bookedAt;

    // Refund decided at cancellation (RefundCalculator), stored as a snapshot: a later change to
    // the cancellation policy must not change what an old cancellation was promised.
    // All three stay null until the booking is cancelled.
    @Column(name = "refund_amount", precision = 10, scale = 2)
    private BigDecimal refundAmount;

    @Column(name = "refund_percent")
    private Integer refundPercent;

    @Column(name = "refund_slab_min_hours")
    private Integer refundSlabMinHours;

    @Enumerated(EnumType.STRING)
    @Column(name = "booking_status", nullable = false, length = 20)
    private BookingStatus bookingStatus;

    @Column(name = "lock_expires_at")
    private LocalDateTime lockExpiresAt;

    @Column
    private LocalDateTime cancelledAt;

    @ManyToOne
    @JoinColumn(name = "cancelled_by_user_id")
    @JsonIgnore
    private AppUser cancelledByUser;

    @OneToMany(mappedBy = "booking", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonIgnore
    private List<BookingSeat> bookingSeats;

    public boolean isGuestBooking() {
        return bookedByUser == null;
    }

    /** True when this booking belongs to the account with this email (never for a guest booking). */
    public boolean isOwnedBy(String userEmail) {
        return bookedByUser != null && userEmail != null && bookedByUser.getEmail().equalsIgnoreCase(userEmail);
    }
}
