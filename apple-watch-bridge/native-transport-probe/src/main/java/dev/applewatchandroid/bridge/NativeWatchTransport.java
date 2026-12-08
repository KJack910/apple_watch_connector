package dev.applewatchandroid.bridge;

/** High-level diagnostic transport. No raw controller or Bluetooth address crosses this boundary. */
interface NativeWatchTransport extends AutoCloseable {
    enum Availability { PUBLIC_API, REQUIRES_PEER_EVIDENCE, UNSUPPORTED_BY_PUBLIC_API }
    enum Capability { DISCOVERY, GATT_INVENTORY, LE_COC, ALTERNATE_BOOTSTRAP,
        SYSTEM_BOND, CUSTOM_OOB_BOND, FIXED_CID, RAW_HCI, AUTHENTICATED_IDS }
    record Candidate(int id, String label, int rssi, boolean connectable) {}
    interface Observer {
        void onCandidatesCleared();
        void onCandidate(Candidate candidate);
        void onReport(String line);
    }
    static Availability availability(Capability capability) {
        return switch (capability) {
            case DISCOVERY, GATT_INVENTORY -> Availability.PUBLIC_API;
            case LE_COC, ALTERNATE_BOOTSTRAP, SYSTEM_BOND, AUTHENTICATED_IDS ->
                    Availability.REQUIRES_PEER_EVIDENCE;
            case CUSTOM_OOB_BOND, FIXED_CID, RAW_HCI -> Availability.UNSUPPORTED_BY_PUBLIC_API;
        };
    }
    // All operations and observer callbacks are serialized on the owning thread.
    void scan(boolean legacyOnly);
    void inspect(int candidateId);
    void inspectNotifications(int candidateId, AppleGattEndpoint endpoint);
    void inspectLinkHold(int candidateId);
    void inspectDynamicServices(int candidateId);
    void inspectStandardReads(int candidateId);
    void inspectEndpointReads(int candidateId, AppleGattEndpoint endpoint);
    void inspectLocalGattServer(int candidateId, CompanionGattProfile.Mode mode);
    void inspectSystemBond(int candidateId);
    void inspectCompanionAssociation(int candidateId, CompanionAssociationProbe probe);
    boolean systemBondObservationActive();
    void stop();
    @Override void close();
}
