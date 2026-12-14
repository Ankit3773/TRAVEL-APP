package com.travel.travelapp.config;

import com.travel.travelapp.entity.CancellationPolicy;
import com.travel.travelapp.repository.CancellationPolicyRepository;
import com.travel.travelapp.service.RefundSlab;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the default cancellation policy on first start, from app.cancellation.default-slabs.
 * After that the database row is the source of truth (it can be changed without a redeploy);
 * changing the property later does not overwrite it.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CancellationPolicySeed implements ApplicationRunner {

    private final CancellationPolicyRepository policyRepository;

    @Value("${app.cancellation.default-slabs}")
    private String defaultSlabs;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        // Parse even when a default exists, so a broken property fails at startup, not at cancel time.
        List<RefundSlab> slabs = RefundSlab.parseList(defaultSlabs);
        if (policyRepository.existsByRouteIsNull()) {
            return;
        }
        CancellationPolicy policy = new CancellationPolicy();
        policy.setName("Default cancellation policy");
        slabs.forEach(slab -> policy.addSlab(slab.minHoursBefore(), slab.refundPercent()));
        policyRepository.save(policy);
        log.info("Seeded default cancellation policy: {}", defaultSlabs);
    }
}
