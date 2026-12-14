package com.travel.travelapp.controller;

import com.travel.travelapp.dto.BookingResponse;
import com.travel.travelapp.dto.GuestBookingRequest;
import com.travel.travelapp.dto.GuestLockResponse;
import com.travel.travelapp.dto.PaymentCheckoutResponse;
import com.travel.travelapp.dto.VerifyPaymentRequest;
import com.travel.travelapp.service.BookingService;
import com.travel.travelapp.service.PublicEndpointRateLimiter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Checkout without an account: lock -> checkout -> verify, the same steps as
 * /api/bookings/locks/**, but public. The lock call returns a guest token; the later calls must
 * send it as X-Guest-Token. A missing or wrong token gets the same 404 as a missing booking.
 */
@RestController
@RequestMapping("/api/guest/bookings")
@RequiredArgsConstructor
@Tag(name = "Guest booking")
public class GuestBookingController {

    public static final String GUEST_TOKEN_HEADER = "X-Guest-Token";

    private final BookingService bookingService;
    private final PublicEndpointRateLimiter rateLimiter;

    @PostMapping("/locks")
    @ResponseStatus(HttpStatus.CREATED)
    public GuestLockResponse lockSeats(
            @Valid @RequestBody GuestBookingRequest request, HttpServletRequest httpRequest) {
        rateLimiter.acquireGuestLock(httpRequest.getRemoteAddr());
        return bookingService.createGuestSeatLock(request);
    }

    @PostMapping("/locks/{bookingId}/payments/checkout")
    public PaymentCheckoutResponse startPaymentCheckout(
            @PathVariable Long bookingId,
            @RequestHeader(name = GUEST_TOKEN_HEADER, required = false) String guestToken) {
        return bookingService.createGuestPaymentCheckout(bookingId, guestToken);
    }

    @PostMapping("/locks/{bookingId}/payments/verify")
    public BookingResponse verifyPayment(
            @PathVariable Long bookingId,
            @Valid @RequestBody VerifyPaymentRequest request,
            @RequestHeader(name = GUEST_TOKEN_HEADER, required = false) String guestToken) {
        return bookingService.verifyGuestPayment(bookingId, request, guestToken);
    }

    @DeleteMapping("/locks/{bookingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void releaseLock(
            @PathVariable Long bookingId,
            @RequestHeader(name = GUEST_TOKEN_HEADER, required = false) String guestToken) {
        bookingService.releaseGuestSeatLock(bookingId, guestToken);
    }
}
