package com.travel.travelapp.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * How much of the fare comes back when a booking is cancelled, by how long before departure.
 * {@code route == null} is the default policy for every trip; a row with a route overrides the
 * default for that one (directional) route. Slabs are read highest {@code minHoursBefore} first.
 */
@Getter
@Setter
@Entity
@Table(name = "cancellation_policies")
public class CancellationPolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 80)
    private String name;

    // Unique: at most one override per route. The single default (NULL route) is enforced by a
    // partial unique index in BookingSchemaConfig.
    @OneToOne
    @JoinColumn(name = "route_id", unique = true)
    private Route route;

    @OneToMany(mappedBy = "policy", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("minHoursBefore DESC")
    private List<CancellationSlab> slabs = new ArrayList<>();

    public void addSlab(int minHoursBefore, int refundPercent) {
        CancellationSlab slab = new CancellationSlab();
        slab.setPolicy(this);
        slab.setMinHoursBefore(minHoursBefore);
        slab.setRefundPercent(refundPercent);
        slabs.add(slab);
    }
}
