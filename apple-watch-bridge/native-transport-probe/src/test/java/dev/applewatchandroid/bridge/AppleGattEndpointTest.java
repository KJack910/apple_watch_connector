package dev.applewatchandroid.bridge;

import org.junit.Test;
import static org.junit.Assert.*;

public class AppleGattEndpointTest {
    @Test public void exactPairsOnly() {
        var continuity = AppleGattEndpoint.CONTINUITY;
        var nearby = AppleGattEndpoint.NEARBY;
        assertTrue(continuity.matches(continuity.service, continuity.characteristic));
        assertTrue(nearby.matches(nearby.service, nearby.characteristic));
        assertFalse(continuity.matches(continuity.service, nearby.characteristic));
        assertFalse(nearby.matches(continuity.service, nearby.characteristic));
        assertFalse(nearby.matches(null, nearby.characteristic));
        assertTrue(nearby.matchesDescriptor(nearby.service, nearby.characteristic, AppleGattEndpoint.CCCD));
        assertFalse(nearby.matchesDescriptor(continuity.service, continuity.characteristic, AppleGattEndpoint.CCCD));
        assertFalse(nearby.matchesDescriptor(nearby.service, nearby.characteristic, null));
    }
}
