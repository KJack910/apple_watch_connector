package dev.applewatchandroid.bridge;
import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
public class CompanionGattProfileTest {
    @Test public void baselineDoesNotExposeFixtureAttributes() {
        var mode = CompanionGattProfile.Mode.STANDARD_DIS;
        assertNull(CompanionGattProfile.label(mode, CompanionGattProfile.FE25, CompanionGattProfile.FE25));
        assertNull(CompanionGattProfile.label(mode, LocalGattReadProfile.SERVICE, CompanionGattProfile.FIRMWARE));
        assertEquals("Android", new String(CompanionGattProfile.readValue(mode,"MODEL","Vendor","Android"), StandardCharsets.UTF_8));
    }
    @Test public void fixtureMatchesUpstreamStaticAttribute() {
        var mode = CompanionGattProfile.Mode.COMPATIBILITY_PROFILE;
        assertEquals("FE25_FIXTURE", CompanionGattProfile.label(mode, CompanionGattProfile.FE25, CompanionGattProfile.FE25));
        assertNull(CompanionGattProfile.label(mode, LocalGattReadProfile.SERVICE, CompanionGattProfile.FE25));
        assertArrayEquals(new byte[]{0x20,0,0,0,0}, CompanionGattProfile.readValue(mode,"FE25_FIXTURE","Vendor","Android"));
        assertTrue(CompanionGattProfile.cccdMatches(mode, CompanionGattProfile.FE25, CompanionGattProfile.FE25, AppleGattEndpoint.CCCD));
        assertFalse(CompanionGattProfile.cccdMatches(mode, LocalGattReadProfile.SERVICE, CompanionGattProfile.FE25, AppleGattEndpoint.CCCD));
    }
    @Test public void acceptsOnlyStandardNotifySubscription() {
        assertEquals(0, CompanionGattProfile.cccdValue(new byte[]{0,0},0,false));
        assertEquals(1, CompanionGattProfile.cccdValue(new byte[]{1,0},0,false));
        assertEquals(-1, CompanionGattProfile.cccdValue(new byte[]{2,0},0,false));
        assertEquals(-1, CompanionGattProfile.cccdValue(new byte[]{1,1},0,false));
        assertEquals(-1, CompanionGattProfile.cccdValue(new byte[]{1,0},1,false));
        assertEquals(-1, CompanionGattProfile.cccdValue(new byte[]{1,0},0,true));
        assertEquals(-1, CompanionGattProfile.cccdValue(null,0,false));
    }
}
