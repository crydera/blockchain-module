package com.crydera.sidecar.tron.repo;

import com.crydera.sidecar.tron.domain.WithdrawalTx;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WithdrawalTxRepository extends JpaRepository<WithdrawalTx, UUID> {
    Optional<WithdrawalTx> findByPaymentId(UUID paymentId);
    Optional<WithdrawalTx> findByTxHash(String txHash);
    List<WithdrawalTx> findByStatusIn(List<WithdrawalTx.Status> statuses);
}
