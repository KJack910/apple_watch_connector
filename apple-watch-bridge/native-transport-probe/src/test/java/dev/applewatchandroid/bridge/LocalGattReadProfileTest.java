package dev.applewatchandroid.bridge;
import org.junit.Test;
import static org.junit.Assert.*;
public class LocalGattReadProfileTest {
    @Test public void onlyTwoExactStandardReadsAreAllowed() {
        assertEquals("MANUFACTURER", LocalGattReadProfile.label(LocalGattReadProfile.SERVICE, LocalGattReadProfile.MANUFACTURER));
        assertEquals("MODEL", LocalGattReadProfile.label(LocalGattReadProfile.SERVICE, LocalGattReadProfile.MODEL));
        assertNull(LocalGattReadProfile.label(GattReadPlan.standard(0x1800), LocalGattReadProfile.MODEL));
        assertNull(LocalGattReadProfile.label(LocalGattReadProfile.SERVICE, GattReadPlan.standard(0x2a25)));
    }
    @Test public void readOffsetsAreBounded() {
        byte[] value = {1,2,3};
        assertArrayEquals(new byte[]{2,3}, LocalGattReadProfile.suffix(value,1));
        assertArrayEquals(new byte[0], LocalGattReadProfile.suffix(value,3));
        assertNull(LocalGattReadProfile.suffix(value,4));
        assertNull(LocalGattReadProfile.suffix(value,-1));
    }
}
