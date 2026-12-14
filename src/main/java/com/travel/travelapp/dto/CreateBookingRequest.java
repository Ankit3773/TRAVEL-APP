package com.travel.travelapp.dto;

import com.travel.travelapp.entity.PaymentMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateBookingRequest {

    @NotNull
    private Long tripScheduleId;

    @Min(1)
    @Max(100)
    private Integer seatNumber;

    private List<@Min(1) @Max(100) Integer> seatNumbers;

    @NotBlank
    @Size(max = 100)
    private String passengerName;

    @NotBlank
    @Size(max = 20)
    private String passengerPhone;

    @NotNull
    private PaymentMode paymentMode;

    // Optional for signed-in customers (older clients send none); one entry per seat when present.
    @Size(max = 6)
    private List<@Valid @NotNull PassengerRequest> passengers;

    // Where the passenger chose to get on and off (null on bookings made before stops existed).
    private Long boardingStopId;
    private Long droppingStopId;
}
