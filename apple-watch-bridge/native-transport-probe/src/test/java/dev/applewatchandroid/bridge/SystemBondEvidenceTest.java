package dev.applewatchandroid.bridge;
import org.junit.Test;
import static org.junit.Assert.*;
public class SystemBondEvidenceTest {
    @Test public void initialNoneDoesNotMeanRejected() {
        var e = new SystemBondEvidence();
        assertNull(e.observe(10));
        assertEquals("NO_BOND_OBSERVED_AT_DEADLINE", e.deadline(10));
        assertFalse(e.sawBonding());
    }
    @Test public void observedReturnToNoneIsDistinctFromTimeout() {
        var e = new SystemBondEvidence();
        assertNull(e.observe(11));
        assertTrue(e.sawBonding());
        assertEquals("RETURNED_TO_BOND_NONE", e.observe(10));
    }
    @Test public void bondedOnlyReportsSystemObservation() {
        var e = new SystemBondEvidence();
        assertEquals("SYSTEM_BOND_OBSERVED", e.observe(12));
        assertEquals("BONDING_AT_DEADLINE", new SystemBondEvidence().deadline(11));
    }
}
