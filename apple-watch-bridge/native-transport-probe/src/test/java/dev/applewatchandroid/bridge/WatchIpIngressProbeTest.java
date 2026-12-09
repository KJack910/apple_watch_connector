package dev.applewatchandroid.bridge;
import org.junit.Test;
import static org.junit.Assert.*;

public class WatchIpIngressProbeTest {
    @Test public void acceptsOnlyPrivateIpv4() throws Exception {
        assertEquals("192.168.1.5", WatchIpIngressProbe.parse("192.168.1.5").getHostAddress());
        for (String invalid : new String[]{"8.8.8.8", "127.0.0.1", "localhost", "192.168.1.999", "fe80::1"}) {
            try { WatchIpIngressProbe.parse(invalid); fail("accepted invalid peer"); }
            catch (IllegalArgumentException expected) {}
        }
    }
    @Test public void subnetComparison() throws Exception {
        assertTrue(WatchIpIngressProbe.sameSubnet(WatchIpIngressProbe.parse("192.168.1.5"), WatchIpIngressProbe.parse("192.168.1.10"), 24));
        assertFalse(WatchIpIngressProbe.sameSubnet(WatchIpIngressProbe.parse("192.168.1.5"), WatchIpIngressProbe.parse("192.168.2.10"), 24));
    }
    @Test public void headerShapeDoesNotEstablishAuthentication() {
        byte[] ike = new byte[28]; ike[17] = 0x20; ike[27] = 28;
        assertEquals("IKEV2_SHAPED", WatchIpIngressProbe.classify(500, ike, 28));
        assertEquals("OTHER", WatchIpIngressProbe.classify(500, ike, 27));
        byte[] encapsulated = new byte[32]; System.arraycopy(ike, 0, encapsulated, 4, 28);
        assertEquals("IKEV2_SHAPED", WatchIpIngressProbe.classify(4500, encapsulated, 32));
        encapsulated[0] = 1;
        assertEquals("ESP_SHAPED", WatchIpIngressProbe.classify(4500, encapsulated, 32));
        assertEquals("OTHER", WatchIpIngressProbe.classify(4500, encapsulated, 1));
    }
}
