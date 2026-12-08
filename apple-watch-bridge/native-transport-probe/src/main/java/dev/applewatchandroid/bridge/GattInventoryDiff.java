package dev.applewatchandroid.bridge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Order-independent comparison of public, bounded GATT topology metadata.
 * Parent paths and multiplicity matter. Truncated snapshots are inconclusive.
 * Does not infer protocol identity, endpoint reachability or authentication. */
final class GattInventoryDiff {
    enum Result { UNCHANGED, CHANGED, INCONCLUSIVE }
    static Result compare(GattInventory previous, GattInventory current) {
        if (previous == null || current == null || previous.truncated() || current.truncated())
            return Result.INCONCLUSIVE;
        return canonical(previous.lines()).equals(canonical(current.lines()))
                ? Result.UNCHANGED : Result.CHANGED;
    }
    private static List<String> canonical(List<String> rows) {
        List<String> result = new ArrayList<>();
        String service = "", characteristic = "";
        for (String line : rows) {
            String row = line.trim();
            if (row.startsWith("SERVICE ")) {
                service = row;
                characteristic = "";
                result.add(service);
            } else if (row.startsWith("CHARACTERISTIC ")) {
                characteristic = row;
                result.add(service + "/" + characteristic);
            } else if (row.startsWith("DESCRIPTOR ")) {
                result.add(service + "/" + characteristic + "/" + row);
            }
        }
        Collections.sort(result);
        return result;
    }
    private GattInventoryDiff() {}
}
