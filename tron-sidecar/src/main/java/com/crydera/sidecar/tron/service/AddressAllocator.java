package com.crydera.sidecar.tron.service;

import com.crydera.sidecar.tron.chain.AddressDeriver;
import com.crydera.sidecar.tron.domain.DepositAddress;
import com.crydera.sidecar.tron.repo.DepositAddressRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AddressAllocator {

    private final DepositAddressRepository addressRepo;
    private final AddressDeriver deriver;

    @Transactional
    public DepositAddress allocate(UUID context) {
        return addressRepo.findByAllocatedTo(context).orElseGet(() -> {
            DepositAddress addr = addressRepo.findFirstFree().orElseGet(this::deriveNew);
            addr.setAllocatedTo(context);
            addr.setAllocatedAt(Instant.now());
            return addressRepo.save(addr);
        });
    }

    private DepositAddress deriveNew() {
        long next = addressRepo.count();
        AddressDeriver.Derived d = deriver.derive(next);
        return addressRepo.save(DepositAddress.builder()
                .address(d.address())
                .hdPath(d.hdPath())
                .privateKey(d.privateKey())
                .build());
    }
}
