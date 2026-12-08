package dev.applewatchandroid.bridge;
import org.junit.Test;
import static org.junit.Assert.*;
public class PairingAssessmentTest {
    @Test public void actualSharedCoreRunsOffline() { assertTrue(PairingCoreCheck.run().passed()); }
    @Test public void ordinaryBondCannotAssertApplePairing() {
        String result = CompanionAssessment.report(true,true,true,true,2,1,true,12);
        assertTrue(result.contains("systemBond=SYSTEM_BOND_OBSERVED"));
        assertTrue(result.contains("appleAuthentication=NOT_TESTED"));
        assertTrue(result.contains("watchReady=false"));
        assertTrue(result.contains("proprietaryTransport=NOT_ESTABLISHED"));
    }
    @Test public void incompleteTransportStaysExplicit() {
        String result = CompanionAssessment.report(true,true,false,false,0,0,false,10);
        assertTrue(result.contains("remoteInventory=false"));
        assertTrue(result.contains("systemBond=NONE"));
        assertTrue(result.contains("nextGate=AUTHORIZED_BOOTSTRAP_TRANSPORT"));
    }
}
