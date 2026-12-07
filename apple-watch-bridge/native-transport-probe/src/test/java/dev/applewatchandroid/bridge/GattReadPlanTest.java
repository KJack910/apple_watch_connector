package dev.applewatchandroid.bridge;
import org.junit.Test;
import static org.junit.Assert.*;
public class GattReadPlanTest {
    @Test public void standardPlanContainsOnlyFourStandardCharacteristics() {
        var steps = GattReadPlan.standardReads();
        assertEquals(4, steps.size());
        for (var step : steps) assertNull(step.descriptor());
    }
    @Test public void descriptorPlanIsExactAndNotPayload() {
        var endpoint = AppleGattEndpoint.NEARBY;
        var steps = GattReadPlan.endpointReads(endpoint);
        assertEquals(2, steps.size());
        assertTrue(steps.get(0).matches(endpoint.service, endpoint.characteristic, AppleGattEndpoint.CCCD));
        assertFalse(steps.get(0).matches(endpoint.service, endpoint.characteristic, null));
        assertEquals("DISABLED", GattReadPlan.descriptorState(steps.get(0), new byte[]{0,0}));
        assertEquals("NOTIFY_ENABLED", GattReadPlan.descriptorState(steps.get(0), new byte[]{1,0}));
        assertEquals("RESERVED_BITS", GattReadPlan.descriptorState(steps.get(0), new byte[]{4,0}));
        assertEquals("NOT_DECODED", GattReadPlan.descriptorState(steps.get(0), new byte[]{1}));
        assertEquals("RELIABLE_WRITE=true,WRITABLE_AUXILIARIES=false", GattReadPlan.descriptorState(steps.get(1), new byte[]{1,0}));
    }
    @Test public void securityErrorsStopSequence() {
        for (int status : new int[]{5,8,12,15}) assertTrue(GattReadPlan.securityStatus(status));
        assertFalse(GattReadPlan.securityStatus(0));
    }
}
