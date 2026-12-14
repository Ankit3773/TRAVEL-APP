package com.travel.travelapp.controller;

import com.travel.travelapp.dto.TicketLookupRequest;
import com.travel.travelapp.dto.TicketResponse;
import com.travel.travelapp.service.TicketService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public "Find my ticket" / "Cancel ticket" by PNR + mobile number. */
@RestController
@RequestMapping("/api/tickets")
@RequiredArgsConstructor
@Tag(name = "Tickets")
public class TicketController {

    private final TicketService ticketService;

    @PostMapping("/lookup")
    public TicketResponse lookup(@Valid @RequestBody TicketLookupRequest request) {
        return ticketService.findTicket(request.getPnr(), request.getPhone());
    }

    @PostMapping("/cancel")
    public TicketResponse cancel(@Valid @RequestBody TicketLookupRequest request) {
        return ticketService.cancelTicket(request.getPnr(), request.getPhone());
    }
}
