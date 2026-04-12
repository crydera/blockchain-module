package com.crydera.sidecar.tron.chain;

public interface AddressDeriver {

    Derived derive(long index);

    record Derived(String address, String privateKey, String hdPath) {}
}
