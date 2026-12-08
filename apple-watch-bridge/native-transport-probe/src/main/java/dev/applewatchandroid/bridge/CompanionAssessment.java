package dev.applewatchandroid.bridge;

/** Public Bluetooth facts never imply authenticated Apple pairing. */
final class CompanionAssessment {
    static String report(boolean server, boolean serverLink, boolean clientLink, boolean inventory,
                         int reads, int cccdWrites, boolean bondAttempted, int bond) {
        String system = bond == 12 ? "SYSTEM_BOND_OBSERVED" : bond == 11 ? "BONDING"
                : bond == 10 ? "NONE" : "UNKNOWN";
        return "COMPANION_ASSESSMENT; serverRegistered=" + server + "; serverLink=" + serverLink
                + "; clientLink=" + clientLink + "; remoteInventory=" + inventory
                + "; inboundReads=" + reads + "; cccdWrites=" + cccdWrites
                + "; systemBondAttempted=" + bondAttempted + "; systemBond=" + system
                + "; proprietaryTransport=NOT_ESTABLISHED; appleAuthentication=NOT_TESTED"
                + "; applePairing=NOT_TESTED; activation=NOT_TESTED; ids=NOT_TESTED"
                + "; reconnect=NOT_TESTED; nextGate=AUTHORIZED_BOOTSTRAP_TRANSPORT; watchReady=false";
    }
    private CompanionAssessment() {}
}
