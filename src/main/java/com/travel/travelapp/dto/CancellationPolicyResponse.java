package com.travel.travelapp.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * The cancellation policy of one trip, as rows for a "cancel between ... and ... -> X% back"
 * table. Times are Indian local time, like the trip's departure.
 */
public record CancellationPolicyResponse(
        Long scheduleId,
        String policyName,
        LocalDateTime departureAt,
        List<Row> rows) {

    /**
     * @param maxHoursBefore null on the first row (any time earlier)
     * @param from           null on the first row; otherwise the window opens just after this time
     * @param until          the latest moment this row applies (departure itself for the 0-hour row,
     *                       which is exclusive: at departure cancelling is no longer possible)
     * @param passed         this window is already over (server time)
     * @param appliesNow     cancelling right now would use this row
     */
    public record Row(
            int minHoursBefore,
            Integer maxHoursBefore,
            int refundPercent,
            LocalDateTime from,
            LocalDateTime until,
            boolean passed,
            boolean appliesNow) {
    }
}
