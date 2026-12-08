package dev.applewatchandroid.bridge;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.le.ScanFilter;
import android.companion.AssociationInfo;
import android.companion.AssociationRequest;
import android.companion.BluetoothLeDeviceFilter;
import android.companion.CompanionDeviceManager;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.function.Consumer;

/** User-approved CDM association diagnostic, not Bluetooth or Apple pairing.
 * No bond request, private data sync, profile connection, hidden API, or protocol writes.
 * The selected address stays in memory and is never logged. */
@SuppressLint("MissingPermission")
final class CompanionAssociationProbe {
    static final int REQUEST_CODE = 82;
    private static final long DEADLINE_MS = 120000;
    private final Activity activity;
    private final Consumer<String> log;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean closed, active;
    private long epoch, started;
    private BluetoothDevice selected;
    private CompanionDeviceManager manager;

    CompanionAssociationProbe(Activity activity, Consumer<String> log) {
        this.activity = activity;
        this.log = log;
    }
    boolean active() { return active; }
    private boolean current(long token) { return !closed && active && token == epoch; }
    private boolean has(String permission) {
        return activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }
    private void snapshot(String phase) {
        int count = -1, watchProfiles = -1;
        try {
            if (manager != null) {
                var entries = manager.getMyAssociations();
                count = entries.size();
                watchProfiles = 0;
                for (AssociationInfo info : entries) {
                    if (AssociationRequest.DEVICE_PROFILE_WATCH.equals(info.getDeviceProfile())) watchProfiles++;
                }
            }
        } catch (RuntimeException ignored) {}
        log.accept("ASSOCIATION_CAPABILITIES phase=" + phase + "; ownedAssociations=" + count
                + "; watchProfiles=" + watchProfiles
                + "; bluetoothConnect=" + has("android.permission.BLUETOOTH_CONNECT")
                + "; bluetoothScan=" + has("android.permission.BLUETOOTH_SCAN")
                + "; bluetoothPrivileged=" + has("android.permission.BLUETOOTH_PRIVILEGED")
                + "; watchReady=false; applePairing=NOT_TESTED");
    }
    void inspectSaved() {
        if (closed) return;
        manager = activity.getSystemService(CompanionDeviceManager.class);
        snapshot("PERSISTENCE_CHECK");
    }
    void start(BluetoothDevice target) {
        if (closed || active) return;
        manager = activity.getSystemService(CompanionDeviceManager.class);
        if (manager == null) { log.accept("ASSOCIATION_SUMMARY result=MANAGER_UNAVAILABLE; watchReady=false"); return; }
        selected = target;
        active = true;
        started = SystemClock.elapsedRealtime();
        final long token = ++epoch;
        try {
            snapshot("BEFORE");
            final String address = target.getAddress();
            // The chooser is restricted to the freshly selected peer, not every nearby device.
            BluetoothLeDeviceFilter filter = new BluetoothLeDeviceFilter.Builder()
                    .setScanFilter(new ScanFilter.Builder().setDeviceAddress(address).build()).build();
            AssociationRequest request = new AssociationRequest.Builder()
                    .setSingleDevice(true).addDeviceFilter(filter)
                    .setDeviceProfile(AssociationRequest.DEVICE_PROFILE_WATCH).build();
            log.accept("ASSOCIATION_START profile=WATCH; selectedPeerFilter=true; explicitSystemConsent=true; bondRequestedByProbe=false");
            manager.associate(request, activity.getMainExecutor(), new CompanionDeviceManager.Callback() {
                @Override public void onAssociationPending(IntentSender sender) {
                    if (!current(token)) return;
                    try {
                        log.accept("ASSOCIATION_CHOOSER pending=true");
                        activity.startIntentSenderForResult(sender, REQUEST_CODE, null, 0, 0, 0);
                    } catch (IntentSender.SendIntentException | RuntimeException error) {
                        finish(token, "CHOOSER_ERROR_" + error.getClass().getSimpleName(), false, false);
                    }
                }
                @Override public void onAssociationCreated(AssociationInfo info) {
                    if (!current(token)) return;
                    boolean match = info != null && info.getDeviceMacAddress() != null
                            && address.equalsIgnoreCase(info.getDeviceMacAddress().toString());
                    boolean profile = info != null && AssociationRequest.DEVICE_PROFILE_WATCH.equals(info.getDeviceProfile());
                    finish(token, match && profile ? "ASSOCIATION_OBSERVED" : "ASSOCIATION_PEER_OR_PROFILE_UNVERIFIED", match, profile);
                }
                @Override public void onFailure(CharSequence error) {
                    // System error text may contain a device identifier; never print it.
                    finish(token, "SYSTEM_ASSOCIATION_FAILED", false, false);
                }
            });
            main.postDelayed(() -> finish(token, "OBSERVATION_DEADLINE", false, false), DEADLINE_MS);
        } catch (RuntimeException error) {
            finish(token, "REQUEST_ERROR_" + error.getClass().getSimpleName(), false, false);
        }
    }
    void activityResult(int resultCode) {
        if (!active || closed) return;
        log.accept("ASSOCIATION_ACTIVITY_RESULT code=" + resultCode);
        // Only onAssociationCreated confirms the association, not an activity result.
        if (resultCode != Activity.RESULT_OK) finish(epoch, "CHOOSER_NOT_APPROVED", false, false);
    }
    private void finish(long token, String result, boolean match, boolean profile) {
        if (!current(token)) return;
        int bond = -1;
        try { bond = selected.getBondState(); } catch (RuntimeException ignored) {}
        snapshot("AFTER");
        log.accept("ASSOCIATION_SUMMARY result=" + result + "; peerMatched=" + match
                + "; watchProfile=" + profile + "; systemBondState=" + bond
                + "; elapsedMs=" + (SystemClock.elapsedRealtime() - started)
                + "; bondRequestedByProbe=false; bootstrap=UNVERIFIED; applePairing=NOT_TESTED; watchReady=false");
        active = false;
        selected = null;
        main.removeCallbacksAndMessages(null);
    }
    void close() {
        // Closing observation does not revoke a system association already approved.
        closed = true; active = false; selected = null; ++epoch;
        main.removeCallbacksAndMessages(null);
    }
}
