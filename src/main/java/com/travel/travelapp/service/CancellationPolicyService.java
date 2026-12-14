package com.travel.travelapp.service;

import com.travel.travelapp.entity.CancellationPolicy;
import com.travel.travelapp.entity.Route;
import com.travel.travelapp.repository.CancellationPolicyRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Finds the policy that applies to a route: its own override if it has one, else the default. */
@Service
@RequiredArgsConstructor
public class CancellationPolicyService {

    private final CancellationPolicyRepository policyRepository;

    @Transactional(readOnly = true)
    public CancellationPolicy policyFor(Route route) {
        return policyRepository.findByRouteId(route.getId())
                .or(policyRepository::findFirstByRouteIsNullOrderByIdAsc)
                .orElseThrow(() -> new IllegalStateException("No default cancellation policy (see CancellationPolicySeed)"));
    }

    /** The policy's slabs as checked values, highest hours first. */
    @Transactional(readOnly = true)
    public List<RefundSlab> slabsFor(Route route) {
        return RefundSlab.validated(policyFor(route).getSlabs().stream()
                .map(slab -> new RefundSlab(slab.getMinHoursBefore(), slab.getRefundPercent()))
                .toList());
    }
}
