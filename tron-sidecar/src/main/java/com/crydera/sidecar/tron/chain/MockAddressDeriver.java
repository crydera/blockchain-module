package com.crydera.sidecar.tron.chain;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "trc20.address-deriver.real", havingValue = "false")
public class MockAddressDeriver implements AddressDeriver {
    @Override
    public Derived derive(long index) {
        String suffix = String.format("%033d", index);
        return new Derived("T" + suffix, "MOCK_PRIVATE_KEY_" + index, "mock:" + index);
    }
}
