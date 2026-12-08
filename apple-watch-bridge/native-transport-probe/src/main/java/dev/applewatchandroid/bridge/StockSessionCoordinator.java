package dev.applewatchandroid.bridge;

import java.util.Objects;
import java.util.EnumMap;

/** Offline acceptance model. Not wired to live pairing; no physical readiness.
 * Caller serializes access on one owning thread. */
final class StockSessionCoordinator {
    enum Gate { BOOTSTRAP, AUTHENTICATED_BOND, NORMAL_LINK, SETUP, RECONNECT }
    enum State { IDLE, DISCOVERED, LINK_OBSERVED, BLOCKED, MODEL_COMPLETE, STOPPED }
    private final EnumMap<Gate, StockCapabilityResolver.Status> evidence =
            new EnumMap<>(Gate.class);
    private long epoch;
    private State state = State.IDLE;
    private boolean association;

    long begin() {
        evidence.clear();
        association = false;
        state = State.DISCOVERED;
        return ++epoch;
    }
    boolean linkObserved(long token) {
        if (token != epoch || state != State.DISCOVERED) return false;
        state = State.LINK_OBSERVED;
        return true;
    }
    boolean associationObserved(long token) {
        if (token != epoch || state == State.IDLE || state == State.STOPPED) return false;
        association = true;
        return true;
    }
    boolean assess(long token, Gate gate, StockCapabilityResolver.Evidence observation) {
        if (token != epoch || (state != State.LINK_OBSERVED &&
                state != State.BLOCKED)) return false;
        Objects.requireNonNull(gate);
        Objects.requireNonNull(observation);
        if (gate != nextGate()) return false;
        StockCapabilityResolver.Status status = observation.status();
        evidence.put(gate, status);
        if (status != StockCapabilityResolver.Status.VERIFIED) state = State.BLOCKED;
        else state = nextGate() == null ? State.MODEL_COMPLETE : State.LINK_OBSERVED;
        return true;
    }
    Gate nextGate() {
        for (Gate gate : Gate.values()) {
            if (evidence.get(gate) != StockCapabilityResolver.Status.VERIFIED) return gate;
        }
        return null;
    }
    State state() { return state; }
    boolean associationObserved() { return association; }
    StockCapabilityResolver.Status status(Gate gate) {
        return evidence.getOrDefault(gate, StockCapabilityResolver.Status.EVIDENCE_REQUIRED);
    }
    boolean stop(long token) {
        if (token != epoch || state == State.IDLE || state == State.STOPPED) return false;
        ++epoch;
        evidence.clear();
        association = false;
        state = State.STOPPED;
        return true;
    }
}
