package com.travel.travelapp.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** "If you cancel now you get {@code refundAmount} back" - nothing is changed by asking. */
public record RefundQuoteResponse(
        BigDecimal amountPaid,
        BigDecimal refundAmount,
        int refundPercent,
        int slabMinHoursBefore,
        LocalDateTime departureAt,
        LocalDateTime quotedAt) {
}
