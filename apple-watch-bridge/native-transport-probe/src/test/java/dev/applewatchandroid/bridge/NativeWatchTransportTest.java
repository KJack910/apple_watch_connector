package dev.applewatchandroid.bridge;

import org.junit.Test;
import static org.junit.Assert.*;
import static dev.applewatchandroid.bridge.NativeWatchTransport.Capability.*;
import static dev.applewatchandroid.bridge.NativeWatchTransport.Availability.*;

public class NativeWatchTransportTest {
    @Test public void publicSdkDoesNotProvideRawController() {
        assertEquals(UNSUPPORTED_BY_PUBLIC_API, NativeWatchTransport.availability(RAW_HCI));
        assertEquals(UNSUPPORTED_BY_PUBLIC_API, NativeWatchTransport.availability(FIXED_CID));
        assertEquals(UNSUPPORTED_BY_PUBLIC_API, NativeWatchTransport.availability(CUSTOM_OOB_BOND));
    }
    @Test public void discoveryIsNotPairingOrIds() {
        assertEquals(PUBLIC_API, NativeWatchTransport.availability(DISCOVERY));
        assertEquals(PUBLIC_API, NativeWatchTransport.availability(GATT_INVENTORY));
        assertEquals(REQUIRES_PEER_EVIDENCE, NativeWatchTransport.availability(LE_COC));
        assertEquals(REQUIRES_PEER_EVIDENCE, NativeWatchTransport.availability(ALTERNATE_BOOTSTRAP));
        assertEquals(REQUIRES_PEER_EVIDENCE, NativeWatchTransport.availability(SYSTEM_BOND));
        assertEquals(REQUIRES_PEER_EVIDENCE, NativeWatchTransport.availability(AUTHENTICATED_IDS));
    }
    @Test public void candidateProjectionContainsOnlyLocalIdentityAndMetadata() {
        var candidate = new NativeWatchTransport.Candidate(1, "Candidate 1", -42, false);
        assertEquals(1, candidate.id());
        assertFalse(candidate.connectable());
        assertEquals(-42, candidate.rssi());
    }
}
