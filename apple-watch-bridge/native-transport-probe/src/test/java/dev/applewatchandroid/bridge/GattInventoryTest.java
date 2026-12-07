package dev.applewatchandroid.bridge;

import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

public class GattInventoryTest {
    @Test public void metadataDoesNotProveBootstrap() {
        GattInventory inv = new GattInventory();
        inv.service(GattInventory.NANO);
        inv.characteristic(GattInventory.NANO, GattInventory.NANO_CONTROL, GattInventory.WRITE);
        inv.descriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"));
        assertTrue(inv.summary().contains("nanoWritableAdvertised=true"));
        assertTrue(inv.summary().contains("bootstrap=UNVERIFIED"));
        assertTrue(inv.summary().contains("watchReady=false"));
    }
    @Test public void wrongServiceDoesNotMatch() {
        GattInventory inv = new GattInventory();
        UUID other = new UUID(0, 1);
        inv.service(other);
        inv.characteristic(other, GattInventory.NANO_CONTROL, GattInventory.WRITE);
        assertTrue(inv.summary().contains("nanoControl=false"));
    }
    @Test public void boundedInventoryRetainsCounts() {
        GattInventory inv = new GattInventory();
        for (int i = 0; i < 200; i++) inv.service(GattInventory.NANO);
        assertEquals(GattInventory.MAX_ROWS, inv.lines().size());
        assertTrue(inv.summary().contains("services=200;"));
        assertTrue(inv.summary().contains("truncated=true"));
    }
    @Test public void decodesPropertyBits() {
        assertEquals("READ|WRITE|NOTIFY", GattInventory.propertyNames(0x1a));
    }
}
