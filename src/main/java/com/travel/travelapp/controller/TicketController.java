package com.travel.travelapp.controller;

import com.travel.travelapp.dto.RefundQuoteResponse;
import com.travel.travelapp.dto.TicketLookupRequest;
import com.travel.travelapp.dto.TicketResponse;
import com.travel.travelapp.service.PublicEndpointRateLimiter;
import com.travel.travelapp.service.TicketService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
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
    private final PublicEndpointRateLimiter rateLimiter;

    @PostMapping("/lookup")
    public TicketResponse lookup(
            @Valid @RequestBody TicketLookupRequest request, HttpServletRequest httpRequest) {
        rateLimiter.acquireTicketLookup(httpRequest.getRemoteAddr());
        return ticketService.findTicket(request.getPnr(), request.getPhone());
    }

    /** The refund a cancel would give now. Counts against the lookup limit (it reveals the ticket). */
    @PostMapping("/refund-quote")
    public RefundQuoteResponse refundQuote(
            @Valid @RequestBody TicketLookupRequest request, HttpServletRequest httpRequest) {
        rateLimiter.acquireTicketLookup(httpRequest.getRemoteAddr());
        return ticketService.quoteTicketCancellation(request.getPnr(), request.getPhone());
    }

    @PostMapping("/cancel")
    public TicketResponse cancel(
            @Valid @RequestBody TicketLookupRequest request, HttpServletRequest httpRequest) {
        rateLimiter.acquireTicketCancel(httpRequest.getRemoteAddr());
        return ticketService.cancelTicket(request.getPnr(), request.getPhone());
    }
}
