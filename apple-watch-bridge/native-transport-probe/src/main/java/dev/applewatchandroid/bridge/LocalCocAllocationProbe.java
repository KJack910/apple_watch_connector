package dev.applewatchandroid.bridge;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothServerSocket;
import android.content.Context;
import android.content.pm.PackageManager;
import java.io.IOException;

/** Local public SDK allocation control. No selected peer, accept, connect,
 * advertisement, application payload or Apple authentication. */
final class LocalCocAllocationProbe {
    @SuppressLint("MissingPermission")
    static String run(Context context) {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) return result("PERMISSION_DENIED", false);
        boolean allocated = false;
        try {
            BluetoothManager manager = context.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null || !adapter.isEnabled()) return result("BLUETOOTH_UNAVAILABLE_OR_OFF", false);
            boolean valid;
            try (BluetoothServerSocket socket = adapter.listenUsingL2capChannel()) {
                allocated = true;
                int psm = socket.getPsm();
                valid = psm >= 128 && psm <= 255;
            }
            return result(valid ? "ALLOCATED_AND_CLOSED" : "UNEXPECTED_PSM_AND_CLOSED", true);
        } catch (IOException | RuntimeException error) {
            return result("ERROR_" + error.getClass().getSimpleName(), allocated);
        }
    }

    private static String result(String status, boolean allocated) {
        return "LOCAL_COC_SUMMARY milestone=ANT-09B; result=" + status
                + "; allocated=" + allocated + "; peerConnection=NOT_TESTED"
                + "; appleBootstrap=UNVERIFIED; watchReady=false";
    }
    private LocalCocAllocationProbe() {}
}
