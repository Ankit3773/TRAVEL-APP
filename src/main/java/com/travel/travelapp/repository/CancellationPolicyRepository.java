package com.travel.travelapp.repository;

import com.travel.travelapp.entity.CancellationPolicy;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CancellationPolicyRepository extends JpaRepository<CancellationPolicy, Long> {

    @EntityGraph(attributePaths = "slabs")
    Optional<CancellationPolicy> findByRouteId(Long routeId);

    @EntityGraph(attributePaths = "slabs")
    Optional<CancellationPolicy> findFirstByRouteIsNullOrderByIdAsc();

    boolean existsByRouteIsNull();
}
