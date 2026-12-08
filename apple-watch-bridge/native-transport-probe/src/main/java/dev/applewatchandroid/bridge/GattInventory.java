package dev.applewatchandroid.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Classifies only advertised GATT metadata. No value reads, writes or inferred protocol support. */
final class GattInventory {
    static final UUID NANO = UUID.fromString("9aa4730f-b25c-4cc3-b821-c931559fc196");
    static final UUID NANO_CONTROL = UUID.fromString("5f6c6a23-8ac8-400e-810b-017134943460");
    // Android BluetoothGattCharacteristic property bit values; independent of Android at test time.
    static final int READ = 0x02, WRITE_NO_RESPONSE = 0x04, WRITE = 0x08,
            NOTIFY = 0x10, INDICATE = 0x20;
    static final int MAX_ROWS = 128;
    private final List<String> rows = new ArrayList<>();
    private int services, characteristics, descriptors;
    private boolean nano, nanoControl, nanoWritable, truncated;

    void service(UUID uuid) {
        services++;
        nano |= NANO.equals(uuid);
        add("SERVICE " + uuid);
    }
    void characteristic(UUID service, UUID uuid, int properties) {
        characteristics++;
        if (NANO.equals(service) && NANO_CONTROL.equals(uuid)) {
            nanoControl = true;
            nanoWritable |= (properties & (WRITE | WRITE_NO_RESPONSE)) != 0;
        }
        add("  CHARACTERISTIC " + uuid + " properties=0x" + Integer.toHexString(properties)
                + " [" + propertyNames(properties) + "]");
    }
    void descriptor(UUID uuid) {
        descriptors++;
        add("    DESCRIPTOR " + uuid);
    }
    private void add(String row) {
        if (rows.size() < MAX_ROWS) rows.add(row);
        else truncated = true;
    }
    boolean truncated() { return truncated; }
    List<String> lines() { return List.copyOf(rows); }
    String summary() {
        return "GATT_INVENTORY services=" + services + "; characteristics=" + characteristics
                + "; descriptors=" + descriptors + "; nanoService=" + nano
                + "; nanoControl=" + nanoControl + "; nanoWritableAdvertised=" + nanoWritable
                + "; truncated=" + truncated + "; bootstrap=UNVERIFIED; bonding=UNVERIFIED; watchReady=false";
    }
    static String propertyNames(int flags) {
        List<String> names = new ArrayList<>();
        if ((flags & READ) != 0) names.add("READ");
        if ((flags & WRITE) != 0) names.add("WRITE");
        if ((flags & WRITE_NO_RESPONSE) != 0) names.add("WRITE_NO_RESPONSE");
        if ((flags & NOTIFY) != 0) names.add("NOTIFY");
        if ((flags & INDICATE) != 0) names.add("INDICATE");
        return String.join("|", names);
    }
}
