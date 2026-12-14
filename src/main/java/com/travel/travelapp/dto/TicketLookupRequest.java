package com.travel.travelapp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** PNR + mobile number, sent in a POST body so neither ends up in URLs or access logs. */
@Getter
@Setter
public class TicketLookupRequest {

    @NotBlank
    @Size(max = 20)
    private String pnr;

    @NotBlank
    @Size(max = 20)
    private String phone;
}
