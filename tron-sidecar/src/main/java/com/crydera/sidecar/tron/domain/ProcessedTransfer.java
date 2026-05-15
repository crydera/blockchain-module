package com.crydera.sidecar.tron.domain;

import jakarta.persistence.*;
import lombok.*;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "processed_transfers")
@IdClass(ProcessedTransfer.Pk.class)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProcessedTransfer {

    @Id
    @Column(name = "tx_hash")
    private String txHash;

    @Id
    @Column(name = "log_index")
    private int logIndex;

    @Column(name = "watch_id", nullable = false)
    private UUID watchId;

    @Column(name = "processed_at", nullable = false, updatable = false)
    private Instant processedAt;

    @PrePersist
    void onCreate() {
        if (processedAt == null) processedAt = Instant.now();
    }

    @NoArgsConstructor
    @AllArgsConstructor
    public static class Pk implements Serializable {
        private String txHash;
        private int logIndex;
        @Override public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Pk pk)) return false;
            return logIndex == pk.logIndex && Objects.equals(txHash, pk.txHash);
        }
        @Override public int hashCode() { return Objects.hash(txHash, logIndex); }
    }
}
