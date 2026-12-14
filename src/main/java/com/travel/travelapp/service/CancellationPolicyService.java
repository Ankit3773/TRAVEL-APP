package com.travel.travelapp.service;

import com.travel.travelapp.dto.CancellationPolicyResponse;
import com.travel.travelapp.entity.CancellationPolicy;
import com.travel.travelapp.entity.Route;
import com.travel.travelapp.entity.TripSchedule;
import com.travel.travelapp.exception.ResourceNotFoundException;
import com.travel.travelapp.repository.CancellationPolicyRepository;
import com.travel.travelapp.repository.TripScheduleRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Finds the policy that applies to a route: its own override if it has one, else the default. */
@Service
@RequiredArgsConstructor
public class CancellationPolicyService {

    private final CancellationPolicyRepository policyRepository;
    private final TripScheduleRepository tripScheduleRepository;
    private final BookingCutoffPolicy bookingCutoff;

    @Transactional(readOnly = true)
    public CancellationPolicy policyFor(Route route) {
        return policyRepository.findByRouteId(route.getId())
                .or(policyRepository::findFirstByRouteIsNullOrderByIdAsc)
                .orElseThrow(() -> new IllegalStateException("No default cancellation policy (see CancellationPolicySeed)"));
    }

    /** The policy of one trip as table rows with real dates, for the seat-selection page. */
    @Transactional(readOnly = true)
    public CancellationPolicyResponse describeForSchedule(Long scheduleId) {
        TripSchedule schedule = tripScheduleRepository.findById(scheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Schedule not found"));
        CancellationPolicy policy = policyFor(schedule.getRoute());
        LocalDateTime departure = bookingCutoff.departureAt(schedule);

        List<CancellationPolicyResponse.Row> rows = new ArrayList<>();
        Integer previousHours = null;
        for (RefundSlab slab : slabsFor(schedule.getRoute())) {
            rows.add(new CancellationPolicyResponse.Row(
                    slab.minHoursBefore(),
                    previousHours,
                    slab.refundPercent(),
                    previousHours == null ? null : departure.minusHours(previousHours),
                    departure.minusHours(slab.minHoursBefore())));
            previousHours = slab.minHoursBefore();
        }
        return new CancellationPolicyResponse(schedule.getId(), policy.getName(), departure, rows);
    }

    /** The policy's slabs as checked values, highest hours first. */
    @Transactional(readOnly = true)
    public List<RefundSlab> slabsFor(Route route) {
        return RefundSlab.validated(policyFor(route).getSlabs().stream()
                .map(slab -> new RefundSlab(slab.getMinHoursBefore(), slab.getRefundPercent()))
                .toList());
    }
}
