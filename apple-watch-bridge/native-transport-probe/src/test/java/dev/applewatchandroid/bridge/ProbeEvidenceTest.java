package dev.applewatchandroid.bridge;
import org.junit.Test;
import static org.junit.Assert.*;
public class ProbeEvidenceTest {
    @Test public void rejectsLateCallbacks() {
        ProbeEvidence e = new ProbeEvidence();
        long old = e.begin(ProbeEvidence.Stage.CONNECTING);
        e.begin(ProbeEvidence.Stage.STOPPED);
        assertFalse(e.advance(old, ProbeEvidence.Stage.BLE_LINK));
        assertEquals(ProbeEvidence.Stage.STOPPED, e.stage());
    }
    @Test public void neverConfusesGattWithPairing() {
        ProbeEvidence e = new ProbeEvidence();
        long token = e.begin(ProbeEvidence.Stage.CONNECTING);
        assertFalse(e.advance(token, ProbeEvidence.Stage.GATT_INVENTORY));
        assertTrue(e.advance(token, ProbeEvidence.Stage.BLE_LINK));
        assertTrue(e.advance(token, ProbeEvidence.Stage.GATT_INVENTORY));
        assertFalse(e.watchReady());
    }
    @Test public void usesUpstreamPhysicalFixture() {
        byte[] ad = {16, 0x16, 0x25, (byte)0xfe, 6, 0x20, (byte)0x86, (byte)0x93, (byte)0xf4, (byte)0xce, 0x64, 0x38, 0x50, 0, (byte)0xd0, 0x10, 0};
        HciCodec.WatchSetupPayload p = HciCodec.parseWatchSetupPayload(ad);
        assertNotNull(p); assertEquals(4, p.decodedIdentifier.pairingStrategy);
        assertEquals("Watch7,5", p.decodedMetadata.productType());
        assertEquals("26.2.0", p.decodedMetadata.systemVersionString());
    }
}
