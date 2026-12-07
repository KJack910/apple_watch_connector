package dev.applewatchandroid.bridge;

import java.util.UUID;

/** Exact known GATT endpoint pairs; not evidence of a pairing protocol. */
enum AppleGattEndpoint {
    CONTINUITY("d0611e78-bbb4-4591-a5f8-487910ae4366", "8667556c-9a37-4c91-84ed-54ee27d90049"),
    NEARBY("9fa480e0-4967-4542-9390-d343dc5d04ae", "af0badb1-5b99-43cd-917a-a77bc549e3cc");

    static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    final UUID service;
    final UUID characteristic;
    AppleGattEndpoint(String service, String characteristic) {
        this.service = UUID.fromString(service);
        this.characteristic = UUID.fromString(characteristic);
    }
    boolean matches(UUID service, UUID characteristic) {
        return this.service.equals(service) && this.characteristic.equals(characteristic);
    }
    boolean matchesDescriptor(UUID service, UUID characteristic, UUID descriptor) {
        return matches(service, characteristic) && CCCD.equals(descriptor);
    }
}
