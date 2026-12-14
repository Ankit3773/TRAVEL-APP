package com.travel.travelapp.controller;

import com.travel.travelapp.dto.CancellationPolicyResponse;
import com.travel.travelapp.service.CancellationPolicyService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public: the refund table shown before booking. */
@RestController
@RequestMapping("/api/schedules")
@RequiredArgsConstructor
@Tag(name = "Cancellation policy")
public class CancellationPolicyController {

    private final CancellationPolicyService policyService;

    @GetMapping("/{scheduleId}/cancellation-policy")
    public CancellationPolicyResponse policy(@PathVariable Long scheduleId) {
        return policyService.describeForSchedule(scheduleId);
    }
}
