package dev.applewatchandroid.bridge;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Interoperability fixture derived from upstream HalGattServer (blob
 * 5177fd42294c68caa2c8c38701f06a6c937b2fad). These are generic fixture
 * strings, not a genuine device identity or evidence of authentication.
 */
final class CompanionGattProfile {
    enum Mode { STANDARD_DIS, COMPATIBILITY_PROFILE, COMPATIBILITY_WITH_SYSTEM_BOND, COMPANION_ASSESSMENT }
    static final UUID FIRMWARE = GattReadPlan.standard(0x2a26);
    static final UUID FE25 = GattReadPlan.standard(0xfe25);
    static boolean compatibility(Mode mode) { return mode != Mode.STANDARD_DIS; }
    static String label(Mode mode, UUID service, UUID characteristic) {
        String standard = LocalGattReadProfile.label(service, characteristic);
        if (standard != null) return standard;
        if (!compatibility(mode)) return null;
        if (LocalGattReadProfile.SERVICE.equals(service) && FIRMWARE.equals(characteristic)) return "FIRMWARE_FIXTURE";
        if (FE25.equals(service) && FE25.equals(characteristic)) return "FE25_FIXTURE";
        return null;
    }
    static byte[] readValue(Mode mode, String label, String manufacturer, String model) {
        if (label == null) return null;
        if (mode == Mode.STANDARD_DIS) {
            return switch (label) {
                case "MANUFACTURER" -> manufacturer.getBytes(StandardCharsets.UTF_8);
                case "MODEL" -> model.getBytes(StandardCharsets.UTF_8);
                default -> null;
            };
        }
        // Exact static attribute values from the upstream ATT server.
        return switch (label) {
            case "MANUFACTURER" -> "Apple Inc.".getBytes(StandardCharsets.UTF_8);
            case "MODEL" -> "iPhone16,2".getBytes(StandardCharsets.UTF_8);
            case "FIRMWARE_FIXTURE" -> "21.6".getBytes(StandardCharsets.UTF_8);
            case "FE25_FIXTURE" -> new byte[]{0x20,0,0,0,0};
            default -> null;
        };
    }
    static boolean cccdMatches(Mode mode, UUID service, UUID characteristic, UUID descriptor) {
        return compatibility(mode) && FE25.equals(service) && FE25.equals(characteristic)
                && AppleGattEndpoint.CCCD.equals(descriptor);
    }
    static int cccdValue(byte[] bytes, int offset, boolean prepared) {
        if (prepared || offset != 0 || bytes == null || bytes.length != 2 || bytes[1] != 0) return -1;
        return bytes[0] == 0 || bytes[0] == 1 ? bytes[0] : -1;
    }
    private CompanionGattProfile() {}
}
