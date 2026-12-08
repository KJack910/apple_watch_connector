package dev.applewatchandroid.bridge;

import org.junit.Test;
import static org.junit.Assert.*;
import static dev.applewatchandroid.bridge.StockCapabilityResolver.Fact.*;
import static dev.applewatchandroid.bridge.StockCapabilityResolver.Status.*;

public class StockSessionCoordinatorTest {
    private static StockCapabilityResolver.Evidence evidence(
            StockCapabilityResolver.Fact api, StockCapabilityResolver.Fact permission,
            StockCapabilityResolver.Fact peer, StockCapabilityResolver.Fact outcome) {
        return new StockCapabilityResolver.Evidence(api, permission, peer, outcome);
    }
    private static final StockCapabilityResolver.Evidence VERIFIED_EVIDENCE =
            evidence(YES, YES, YES, YES);

    @Test public void apiAvailabilityAloneIsNotEvidence() {
        assertEquals(EVIDENCE_REQUIRED, evidence(YES, YES, UNKNOWN, UNKNOWN).status());
        assertEquals(API_UNAVAILABLE, evidence(NO, YES, YES, YES).status());
        assertEquals(NOT_AUTHORIZED, evidence(YES, NO, YES, YES).status());
        assertEquals(PEER_INCOMPATIBLE, evidence(YES, YES, NO, YES).status());
        assertEquals(TEST_FAILED, evidence(YES, YES, YES, NO).status());
        assertEquals(VERIFIED, VERIFIED_EVIDENCE.status());
    }

    @Test public void associationCannotAdvancePairing() {
        var c = new StockSessionCoordinator();
        long token = c.begin();
        assertTrue(c.associationObserved(token));
        assertTrue(c.linkObserved(token));
        assertEquals(StockSessionCoordinator.Gate.BOOTSTRAP, c.nextGate());
        assertFalse(c.assess(token, StockSessionCoordinator.Gate.AUTHENTICATED_BOND,
                VERIFIED_EVIDENCE));
        assertTrue(c.assess(token, c.nextGate(), evidence(YES, YES, UNKNOWN, UNKNOWN)));
        assertEquals(StockSessionCoordinator.State.BLOCKED, c.state());
        assertEquals(EVIDENCE_REQUIRED, c.status(c.nextGate()));
    }

    @Test public void staleCallbackCannotRestoreStoppedOrNewTrial() {
        var c = new StockSessionCoordinator();
        long first = c.begin();
        assertTrue(c.linkObserved(first));
        assertTrue(c.stop(first));
        assertFalse(c.assess(first, StockSessionCoordinator.Gate.BOOTSTRAP, VERIFIED_EVIDENCE));
        long second = c.begin();
        assertTrue(c.linkObserved(second));
        assertFalse(c.assess(first, StockSessionCoordinator.Gate.BOOTSTRAP, VERIFIED_EVIDENCE));
        assertEquals(StockSessionCoordinator.Gate.BOOTSTRAP, c.nextGate());
    }

    @Test public void completingAllModelGatesRemainsOffline() {
        var c = new StockSessionCoordinator();
        long token = c.begin();
        assertTrue(c.linkObserved(token));
        for (var gate : StockSessionCoordinator.Gate.values()) {
            assertTrue(c.assess(token, gate, VERIFIED_EVIDENCE));
        }
        assertEquals(StockSessionCoordinator.State.MODEL_COMPLETE, c.state());
        assertNull(c.nextGate());
        assertTrue(c.stop(token));
        assertEquals(StockSessionCoordinator.Gate.BOOTSTRAP, c.nextGate());
    }
}
