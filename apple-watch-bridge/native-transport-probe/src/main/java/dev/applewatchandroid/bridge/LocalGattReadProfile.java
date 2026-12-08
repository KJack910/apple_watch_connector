package dev.applewatchandroid.bridge;

import java.util.Arrays;
import java.util.UUID;

/** Minimal standard Device Information profile; no Apple identity or private protocol. */
final class LocalGattReadProfile {
    static final UUID SERVICE = GattReadPlan.standard(0x180a);
    static final UUID MANUFACTURER = GattReadPlan.standard(0x2a29);
    static final UUID MODEL = GattReadPlan.standard(0x2a24);
    static String label(UUID service, UUID characteristic) {
        if (!SERVICE.equals(service)) return null;
        if (MANUFACTURER.equals(characteristic)) return "MANUFACTURER";
        if (MODEL.equals(characteristic)) return "MODEL";
        return null;
    }
    static byte[] suffix(byte[] value, int offset) {
        return offset < 0 || offset > value.length ? null : Arrays.copyOfRange(value, offset, value.length);
    }
    private LocalGattReadProfile() {}
}
