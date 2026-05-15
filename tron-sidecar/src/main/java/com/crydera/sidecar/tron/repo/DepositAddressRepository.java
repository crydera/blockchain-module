package com.crydera.sidecar.tron.repo;

import com.crydera.sidecar.tron.domain.DepositAddress;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface DepositAddressRepository extends JpaRepository<DepositAddress, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
           select d from DepositAddress d
           where d.allocatedTo is null
           order by d.createdAt asc
           """)
    Optional<DepositAddress> findFirstFree();

    long countByAllocatedToIsNull();

    Optional<DepositAddress> findByAllocatedTo(UUID allocatedTo);

    Optional<DepositAddress> findByAddress(String address);
}
