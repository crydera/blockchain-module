package com.crydera.sidecar.tron.repo;

import com.crydera.sidecar.tron.domain.ProcessedTransfer;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedTransferRepository extends JpaRepository<ProcessedTransfer, ProcessedTransfer.Pk> {
    boolean existsByTxHashAndLogIndex(String txHash, int logIndex);
}
