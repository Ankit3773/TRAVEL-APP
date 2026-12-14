package com.travel.travelapp.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * Seat lock request from a customer without an account. Guests always pay online, so there is
 * no payment mode: an unpaid guest lock simply expires. The phone number is checked in
 * BookingService with PhoneNumbers (10-digit Indian mobile).
 */
@Getter
@Setter
public class GuestBookingRequest {

    /** Most seats one guest lock may hold, so one request cannot sweep a whole bus. */
    public static final int MAX_SEATS = 6;

    @NotNull
    private Long tripScheduleId;

    @NotEmpty
    @Size(max = MAX_SEATS)
    private List<@NotNull @Min(1) @Max(100) Integer> seatNumbers;

    @NotBlank
    @Size(max = 20)
    private String contactPhone;

    @Email
    @Size(max = 120)
    private String contactEmail;

    @NotEmpty
    @Size(max = MAX_SEATS)
    private List<@Valid @NotNull PassengerRequest> passengers;

    // Where the passenger chose to get on and off (null on bookings made before stops existed).
    private Long boardingStopId;
    private Long droppingStopId;
}
