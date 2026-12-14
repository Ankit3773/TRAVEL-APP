package com.travel.travelapp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/** "Cancelled at least {@code minHoursBefore} hours before departure -> {@code refundPercent}% back". */
@Getter
@Setter
@Entity
@Table(
        name = "cancellation_policy_slabs",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_cancellation_slab_hours", columnNames = {"policy_id", "min_hours_before"}))
public class CancellationSlab {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "policy_id", nullable = false)
    private CancellationPolicy policy;

    @Column(name = "min_hours_before", nullable = false)
    private Integer minHoursBefore;

    @Column(name = "refund_percent", nullable = false)
    private Integer refundPercent;
}
