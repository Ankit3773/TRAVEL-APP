package com.travel.travelapp.service;

import java.math.BigDecimal;

/** What a cancellation would return: the money, the percentage and the slab that applied. */
public record RefundQuote(BigDecimal refundAmount, int refundPercent, RefundSlab slab) {
}
