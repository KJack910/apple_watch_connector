package dev.applewatchandroid.bridge;

/** Observations only: a GATT link is never evidence of a completed Watch pair. */
final class ProbeEvidence {
    enum Stage { IDLE, SCANNING, CANDIDATE, CONNECTING, BLE_LINK, GATT_INVENTORY, FAILED, STOPPED }
    private long epoch;
    private Stage stage = Stage.IDLE;

    long begin(Stage initial) {
        stage = initial;
        return ++epoch;
    }
    boolean current(long token) { return token == epoch; }
    Stage stage() { return stage; }
    boolean advance(long token, Stage next) {
        if (!current(token)) return false;
        boolean allowed = switch (stage) {
            case SCANNING -> next == Stage.CANDIDATE || next == Stage.FAILED;
            case CANDIDATE -> next == Stage.FAILED;
            case CONNECTING -> next == Stage.BLE_LINK || next == Stage.FAILED;
            case BLE_LINK -> next == Stage.GATT_INVENTORY || next == Stage.FAILED;
            case GATT_INVENTORY -> next == Stage.FAILED;
            default -> false;
        };
        if (allowed) stage = next;
        return allowed;
    }
    boolean watchReady() { return false; }
}
