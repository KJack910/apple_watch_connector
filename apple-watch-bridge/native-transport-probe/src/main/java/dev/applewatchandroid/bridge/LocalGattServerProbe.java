package dev.applewatchandroid.bridge;

import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** Bounded, opt-in server-role experiment; only owner-selected peer reads answered.
 * Android owns ATT discovery and link management. No advertising or private protocol. */
@SuppressLint("MissingPermission")
final class LocalGattServerProbe {
    private final Context context;
    private final Consumer<String> log;
    private final Handler main = new Handler(Looper.getMainLooper());
    private BluetoothGattServer server;
    private BluetoothDevice selected;
    private long epoch, started, connectedAt;
    private boolean registered, connected, connectQueued;
    private int reads, responsesQueued, deniedWrites;
    LocalGattServerProbe(Context context, Consumer<String> log) {
        this.context = context.getApplicationContext();
        this.log = log;
    }
    boolean active() { return selected != null; }
    private boolean current(long token) { return active() && epoch == token; }
    void start(BluetoothDevice device) {
        if (active()) return;
        selected = device; long token = ++epoch;
        started = SystemClock.elapsedRealtime(); connectedAt = 0;
        registered = false; connected = false; connectQueued = false;
        reads = 0; responsesQueued = 0; deniedWrites = 0;
        try {
            if (device.getBondState() != BluetoothDevice.BOND_NONE) {
                finish("INITIAL_STATE_NOT_NONE"); return;
            }
            BluetoothManager manager = context.getSystemService(BluetoothManager.class);
            if (manager == null) { finish("MANAGER_UNAVAILABLE"); return; }
            server = manager.openGattServer(context, new BluetoothGattServerCallback() {
                @Override public void onServiceAdded(int status, BluetoothGattService service) {
                    main.post(() -> serviceAdded(token, status, service));
                }
                @Override public void onConnectionStateChange(BluetoothDevice peer, int status, int newState) {
                    main.post(() -> connectionChanged(token, peer, status, newState));
                }
                @Override public void onCharacteristicReadRequest(BluetoothDevice peer, int requestId,
                                                                   int offset, BluetoothGattCharacteristic characteristic) {
                    main.post(() -> read(token, peer, requestId, offset, characteristic));
                }
                @Override public void onCharacteristicWriteRequest(BluetoothDevice peer, int requestId,
                        BluetoothGattCharacteristic characteristic, boolean preparedWrite,
                        boolean responseNeeded, int offset, byte[] value) {
                    main.post(() -> deny(token, peer, requestId, offset, responseNeeded));
                }
                @Override public void onDescriptorReadRequest(BluetoothDevice peer, int requestId,
                                                                 int offset, BluetoothGattDescriptor descriptor) {
                    main.post(() -> respond(token, peer, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, offset, null));
                }
                @Override public void onDescriptorWriteRequest(BluetoothDevice peer, int requestId,
                        BluetoothGattDescriptor descriptor, boolean preparedWrite, boolean responseNeeded,
                        int offset, byte[] value) {
                    main.post(() -> deny(token, peer, requestId, offset, responseNeeded));
                }
                @Override public void onExecuteWrite(BluetoothDevice peer, int requestId, boolean execute) {
                    main.post(() -> deny(token, peer, requestId, 0, true));
                }
            });
            if (server == null) { finish("OPEN_SERVER_FAILED"); return; }
            BluetoothGattService service = new BluetoothGattService(LocalGattReadProfile.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY);
            for (var uuid : new java.util.UUID[]{LocalGattReadProfile.MANUFACTURER, LocalGattReadProfile.MODEL}) {
                if (!service.addCharacteristic(new BluetoothGattCharacteristic(uuid,
                        BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ))) {
                    finish("ADD_CHARACTERISTIC_FAILED"); return;
                }
            }
            boolean queued = server.addService(service);
            log.accept("SERVER_REGISTER_REQUEST queued=" + queued + "; profile=STANDARD_DIS; advertising=false");
            if (!queued) { finish("ADD_SERVICE_NOT_QUEUED"); return; }
            main.postDelayed(() -> { if (current(token) && !registered) finish("SERVICE_CALLBACK_TIMEOUT"); }, 10000);
        } catch (RuntimeException e) { finish("START_ERROR_" + e.getClass().getSimpleName()); }
    }
    private void serviceAdded(long token, int status, BluetoothGattService service) {
        if (!current(token) || registered || service == null || !LocalGattReadProfile.SERVICE.equals(service.getUuid())) return;
        log.accept("SERVER_REGISTER_RESULT status=" + status);
        if (status != BluetoothGatt.GATT_SUCCESS) { finish("SERVICE_REJECTED"); return; }
        registered = true;
        try {
            connectQueued = server.connect(selected, false);
            log.accept("SERVER_CONNECT_REQUEST queued=" + connectQueued);
            if (!connectQueued) { finish("CONNECT_NOT_QUEUED"); return; }
            main.postDelayed(() -> { if (current(token) && !connected) finish("CONNECTION_TIMEOUT"); }, 20000);
        } catch (RuntimeException e) { finish("CONNECT_ERROR_" + e.getClass().getSimpleName()); }
    }
    private void connectionChanged(long token, BluetoothDevice peer, int status, int state) {
        if (!current(token) || !selected.equals(peer)) return;
        log.accept("SERVER_LINK status=" + status + "; state=" + state);
        if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
            finish("LINK_ENDED_status=" + status + "_state=" + state); return;
        }
        if (state == BluetoothProfile.STATE_CONNECTED && !connected) {
            connected = true; connectedAt = SystemClock.elapsedRealtime();
            main.postDelayed(() -> { if (current(token)) finish("OBSERVATION_COMPLETE"); }, 45000);
        }
    }
    private void read(long token, BluetoothDevice peer, int requestId, int offset, BluetoothGattCharacteristic characteristic) {
        if (!current(token)) return;
        if (!selected.equals(peer) || characteristic == null || characteristic.getService() == null) {
            respond(token, peer, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, offset, null); return;
        }
        String label = LocalGattReadProfile.label(characteristic.getService().getUuid(), characteristic.getUuid());
        if (label == null) { respond(token, peer, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, offset, null); return; }
        reads++;
        String identity = "MANUFACTURER".equals(label) ? Build.MANUFACTURER : Build.MODEL;
        byte[] value = LocalGattReadProfile.suffix(identity.getBytes(StandardCharsets.UTF_8), offset);
        boolean queued = respond(token, peer, requestId, value == null ? BluetoothGatt.GATT_INVALID_OFFSET : BluetoothGatt.GATT_SUCCESS, offset, value);
        if (queued && value != null) responsesQueued++;
        if (reads <= 20) log.accept("SERVER_READ target=" + label + "; responseQueued=" + queued
                + "; validOffset=" + (value != null) + "; payloadLogged=false");
    }
    private void deny(long token, BluetoothDevice peer, int requestId, int offset, boolean responseNeeded) {
        if (!current(token)) return;
        if (selected.equals(peer)) deniedWrites++;
        if (responseNeeded) respond(token, peer, requestId, BluetoothGatt.GATT_WRITE_NOT_PERMITTED, offset, null);
    }
    private boolean respond(long token, BluetoothDevice peer, int requestId, int status, int offset, byte[] value) {
        if (!current(token) || server == null) return false;
        try { return server.sendResponse(peer, requestId, status, offset, value); }
        catch (RuntimeException ignored) { return false; }
    }
    void stop() { if (active()) finish("USER_OR_LIFECYCLE_STOP"); }
    private void finish(String result) {
        if (!active()) return;
        int bond = -1;
        try { bond = selected.getBondState(); } catch (RuntimeException ignored) {}
        long now = SystemClock.elapsedRealtime();
        log.accept("SERVER_SUMMARY result=" + result + "; registered=" + registered
                + "; connectQueued=" + connectQueued + "; linkObserved=" + connected
                + "; reads=" + reads + "; responsesQueued=" + responsesQueued + "; deniedWrites=" + deniedWrites
                + "; sessionDurationMs=" + (now - started) + "; connectedDurationMs=" + (connectedAt == 0 ? 0 : now - connectedAt)
                + "; systemBondState=" + bond + "; discoveryRequestsVisible=false; bootstrap=UNVERIFIED; watchReady=false; applicationPayloadWrites=false");
        BluetoothGattServer old = server; BluetoothDevice peer = selected;
        server = null; selected = null; ++epoch; main.removeCallbacksAndMessages(null);
        if (old != null) {
            try { old.cancelConnection(peer); } catch (RuntimeException ignored) {}
            try { old.clearServices(); } catch (RuntimeException ignored) {}
            try { old.close(); } catch (RuntimeException ignored) {}
        }
    }
}
