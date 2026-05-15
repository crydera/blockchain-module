package com.crydera.sidecar.tron.chain;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.tron.trident.core.key.KeyPair;

@Slf4j
@Primary
@Component
@ConditionalOnProperty(name = "trc20.address-deriver.real", havingValue = "true", matchIfMissing = true)
public class TridentAddressDeriver implements AddressDeriver {

    @Override
    public Derived derive(long index) {
        KeyPair kp = KeyPair.generate();
        String address = kp.toBase58CheckAddress();
        String privateKey = kp.toPrivateKey();
        log.debug("[trident] derived address {}", address);
        return new Derived(address, privateKey, "random:" + index);
    }
}
