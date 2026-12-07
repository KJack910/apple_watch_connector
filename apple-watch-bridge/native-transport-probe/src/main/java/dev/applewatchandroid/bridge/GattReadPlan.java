package dev.applewatchandroid.bridge;

import java.util.List;
import java.util.UUID;

/** Allowlisted read-only ATT controls, independent of Android. */
final class GattReadPlan {
    record Step(String label, UUID service, UUID characteristic, UUID descriptor) {
        boolean matches(UUID s, UUID c, UUID d) {
            return service.equals(s) && characteristic.equals(c)
                    && java.util.Objects.equals(descriptor, d);
        }
    }
    static UUID standard(int id) {
        return UUID.fromString(String.format(java.util.Locale.ROOT,
                "%08x-0000-1000-8000-00805f9b34fb", id));
    }
    static List<Step> standardReads() {
        return List.of(new Step("GAP_NAME", standard(0x1800), standard(0x2a00), null),
                new Step("GAP_APPEARANCE", standard(0x1800), standard(0x2a01), null),
                new Step("DIS_MANUFACTURER", standard(0x180a), standard(0x2a29), null),
                new Step("DIS_MODEL", standard(0x180a), standard(0x2a24), null));
    }
    static List<Step> endpointReads(AppleGattEndpoint endpoint) {
        return List.of(new Step(endpoint + "_CCCD", endpoint.service, endpoint.characteristic, AppleGattEndpoint.CCCD),
                new Step(endpoint + "_EXTENDED_PROPERTIES", endpoint.service, endpoint.characteristic, standard(0x2900)));
    }
    static boolean securityStatus(int status) {
        // ATT insufficient authentication, authorization, key size or encryption.
        return status == 5 || status == 8 || status == 12 || status == 15;
    }
    static String descriptorState(Step step, byte[] value) {
        if (step.descriptor() == null || value == null || value.length != 2) return "NOT_DECODED";
        int bits = (value[0] & 255) | ((value[1] & 255) << 8);
        if (AppleGattEndpoint.CCCD.equals(step.descriptor())) {
            return switch (bits) {
                case 0 -> "DISABLED";
                case 1 -> "NOTIFY_ENABLED";
                case 2 -> "INDICATE_ENABLED";
                case 3 -> "BOTH_ENABLED";
                default -> "RESERVED_BITS";
            };
        }
        if (standard(0x2900).equals(step.descriptor())) {
            if ((bits & ~3) != 0) return "RESERVED_BITS";
            return "RELIABLE_WRITE=" + ((bits & 1) != 0) + ",WRITABLE_AUXILIARIES=" + ((bits & 2) != 0);
        }
        return "NOT_DECODED";
    }
    private GattReadPlan() {}
}
