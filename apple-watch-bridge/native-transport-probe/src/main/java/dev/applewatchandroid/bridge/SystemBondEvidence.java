package dev.applewatchandroid.bridge;

/** Evidence from Android bond-state observations only, never Apple pairing evidence. */
final class SystemBondEvidence {
    static final int NONE = 10, BONDING = 11, BONDED = 12;
    private boolean sawBonding;
    String observe(int state) {
        if (state == BONDING) { sawBonding = true; return null; }
        if (state == BONDED) return "SYSTEM_BOND_OBSERVED";
        if (state == NONE && sawBonding) return "RETURNED_TO_BOND_NONE";
        return null;
    }
    boolean sawBonding() { return sawBonding; }
    String deadline(int state) {
        String observed = observe(state);
        if (observed != null) return observed;
        return state == BONDING ? "BONDING_AT_DEADLINE" : "NO_BOND_OBSERVED_AT_DEADLINE";
    }
    static String label(int state) {
        return switch (state) {
            case NONE -> "BOND_NONE";
            case BONDING -> "BOND_BONDING";
            case BONDED -> "BOND_BONDED";
            default -> "UNKNOWN";
        };
    }
}
