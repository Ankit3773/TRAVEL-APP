package com.travel.travelapp.dto;

/**
 * A guest's seat lock plus the token that proves it is theirs. The raw token is returned only
 * here; the server keeps just its SHA-256. The browser sends it back as the X-Guest-Token header
 * on checkout, verify and release.
 */
public record GuestLockResponse(BookingResponse booking, String guestToken) {
}
