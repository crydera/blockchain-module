package com.crydera.sidecar.tron.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "deposit_addresses")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DepositAddress {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(nullable = false, unique = true)
    private String address;

    @Column(name = "hd_path", nullable = false)
    private String hdPath;

    @Column(name = "private_key")
    private String privateKey;

    @Column(name = "allocated_to")
    private UUID allocatedTo;

    @Column(name = "allocated_at")
    private Instant allocatedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
