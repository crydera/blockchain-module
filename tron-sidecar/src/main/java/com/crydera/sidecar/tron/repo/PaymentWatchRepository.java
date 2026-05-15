package com.crydera.sidecar.tron.repo;

import com.crydera.sidecar.tron.domain.PaymentWatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentWatchRepository extends JpaRepository<PaymentWatch, UUID> {
    Optional<PaymentWatch> findByPaymentId(UUID paymentId);
    Optional<PaymentWatch> findByAddress(String address);
    List<PaymentWatch> findByStatusIn(List<PaymentWatch.Status> statuses);
}
