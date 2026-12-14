package com.travel.travelapp.dto;

import com.travel.travelapp.entity.Gender;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** One traveller. Passengers are matched to the booked seats in ascending seat order. */
@Getter
@Setter
public class PassengerRequest {

    @NotBlank
    @Size(max = 80)
    private String name;

    @NotNull
    @Min(1)
    @Max(120)
    private Integer age;

    @NotNull
    private Gender gender;
}
