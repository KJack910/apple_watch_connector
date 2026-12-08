package dev.applewatchandroid.bridge;

import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.function.Consumer;

/** Bounded, opt-in server-role experiment; only owner-selected peer reads answered.
 * Android owns ATT discovery and link management. Optional static upstream compatibility
 * profile and ordinary OS bond; no advertising, credentials or private pairing stream. */
@SuppressLint("MissingPermission")
final class LocalGattServerProbe {
    private final Context context;
    private final Consumer<String> log;
    private final SystemBondProbe systemBond;
    private CompanionGattProfile.Mode mode;
    private java.util.UUID awaitingService;
    private int servicesRegistered, cccd, cccdWrites, fixtureReads;
    private boolean bondStarted;
    private BluetoothGatt assessmentClient;
    private boolean assessmentClientConnected, assessmentInventory;
    private final Handler main = new Handler(Looper.getMainLooper());
    private BluetoothGattServer server;
    private BluetoothDevice selected;
    private long epoch, started, connectedAt;
    private boolean registered, connected, connectQueued;
    private int reads, responsesQueued, deniedWrites;
    LocalGattServerProbe(Context context, Consumer<String> log, SystemBondProbe systemBond) {
        this.context = context.getApplicationContext();
        this.log = log;
        this.systemBond = systemBond;
    }
    boolean active() { return selected != null; }
    private boolean current(long token) { return active() && epoch == token; }
    void start(BluetoothDevice device, CompanionGattProfile.Mode selectedMode) {
        if (active() || systemBond.active()) return;
        mode = java.util.Objects.requireNonNull(selectedMode);
        awaitingService = null; servicesRegistered = 0; cccd = 0; cccdWrites = 0; fixtureReads = 0; bondStarted = false;
        assessmentClientConnected = false; assessmentInventory = false;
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
                    main.post(() -> readDescriptor(token, peer, requestId, offset, descriptor));
                }
                @Override public void onDescriptorWriteRequest(BluetoothDevice peer, int requestId,
                        BluetoothGattDescriptor descriptor, boolean preparedWrite, boolean responseNeeded,
                        int offset, byte[] value) {
                    int decoded = CompanionGattProfile.cccdValue(value, offset, preparedWrite);
                    main.post(() -> writeDescriptor(token, peer, requestId, descriptor, responseNeeded, offset, decoded));
                }
                @Override public void onExecuteWrite(BluetoothDevice peer, int requestId, boolean execute) {
                    main.post(() -> deny(token, peer, requestId, 0, true));
                }
            });
            if (server == null) { finish("OPEN_SERVER_FAILED"); return; }
            BluetoothGattService service = new BluetoothGattService(LocalGattReadProfile.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY);
            java.util.List<java.util.UUID> attributes = new java.util.ArrayList<>(java.util.List.of(LocalGattReadProfile.MANUFACTURER, LocalGattReadProfile.MODEL));
            if (CompanionGattProfile.compatibility(mode)) attributes.add(CompanionGattProfile.FIRMWARE);
            for (var uuid : attributes) {
                if (!service.addCharacteristic(new BluetoothGattCharacteristic(uuid,
                        BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ))) {
                    finish("ADD_CHARACTERISTIC_FAILED"); return;
                }
            }
            registerService(token, service);
        } catch (RuntimeException e) { finish("START_ERROR_" + e.getClass().getSimpleName()); }
    }
    private void registerService(long token, BluetoothGattService service) {
        if (!current(token)) return;
        awaitingService = service.getUuid();
        java.util.UUID expected = awaitingService;
        boolean queued = server.addService(service);
        log.accept("SERVER_REGISTER_REQUEST queued=" + queued + "; profile=" + mode + "; service="
                + (LocalGattReadProfile.SERVICE.equals(expected) ? "DIS" : "FE25") + "; advertising=false");
        if (!queued) { finish("ADD_SERVICE_NOT_QUEUED"); return; }
        main.postDelayed(() -> { if (current(token) && expected.equals(awaitingService)) finish("SERVICE_CALLBACK_TIMEOUT"); }, 10000);
    }
    private void serviceAdded(long token, int status, BluetoothGattService service) {
        if (!current(token) || registered || service == null || !service.getUuid().equals(awaitingService)) return;
        log.accept("SERVER_REGISTER_RESULT status=" + status + "; profile=" + mode);
        if (status != BluetoothGatt.GATT_SUCCESS) { finish("SERVICE_REJECTED"); return; }
        servicesRegistered++;
        awaitingService = null;
        if (servicesRegistered == 1 && CompanionGattProfile.compatibility(mode)) {
            try {
                BluetoothGattService fe25 = new BluetoothGattService(CompanionGattProfile.FE25, BluetoothGattService.SERVICE_TYPE_PRIMARY);
                BluetoothGattCharacteristic characteristic = new BluetoothGattCharacteristic(CompanionGattProfile.FE25,
                        BluetoothGattCharacteristic.PROPERTY_READ | BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                        BluetoothGattCharacteristic.PERMISSION_READ);
                if (!characteristic.addDescriptor(new BluetoothGattDescriptor(AppleGattEndpoint.CCCD,
                        BluetoothGattDescriptor.PERMISSION_READ | BluetoothGattDescriptor.PERMISSION_WRITE))
                        || !fe25.addCharacteristic(characteristic)) {
                    finish("ADD_FE25_ATTRIBUTE_FAILED"); return;
                }
                registerService(token, fe25);
            } catch (RuntimeException error) { finish("REGISTER_ERROR_" + error.getClass().getSimpleName()); }
            return;
        }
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
            boolean assessment = mode == CompanionGattProfile.Mode.COMPANION_ASSESSMENT;
            boolean withBond = mode == CompanionGattProfile.Mode.COMPATIBILITY_WITH_SYSTEM_BOND;
            main.postDelayed(() -> { if (current(token)) finish("OBSERVATION_COMPLETE"); }, assessment ? 90000 : withBond ? 70000 : 45000);
            if (assessment) startAssessmentClient(token);
            else if (withBond) main.postDelayed(() -> requestBond(token), 5000);
        }
    }
    private void requestBond(long token) {
        if (!current(token) || !connected || bondStarted) return;
        bondStarted = true;
        log.accept("SERVER_BOND_PHASE; profile=" + mode + "; existingLink=true; explicitUserOptIn=true");
        systemBond.start(selected);
    }
    private void startAssessmentClient(long token) {
        try {
            assessmentClient = selected.connectGatt(context, false, new BluetoothGattCallback() {
                @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
                    main.post(() -> assessmentConnection(token,g,status,state));
                }
                @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
                    main.post(() -> assessmentServices(token,g,status));
                }
            }, BluetoothDevice.TRANSPORT_LE);
            if (assessmentClient == null) { finish("ASSESSMENT_CLIENT_UNAVAILABLE"); return; }
            main.postDelayed(() -> {
                if (current(token) && !assessmentInventory) finish("ASSESSMENT_INVENTORY_TIMEOUT");
            }, 15000);
        } catch (RuntimeException error) { finish("ASSESSMENT_CLIENT_ERROR_" + error.getClass().getSimpleName()); }
    }
    private void assessmentConnection(long token, BluetoothGatt g, int status, int state) {
        if (!current(token) || g != assessmentClient) return;
        log.accept("ASSESSMENT_CLIENT_LINK status=" + status + "; state=" + state);
        if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
            finish("ASSESSMENT_CLIENT_LINK_ENDED"); return;
        }
        if (state == BluetoothProfile.STATE_CONNECTED && !assessmentClientConnected) {
            assessmentClientConnected = true;
            try {
                if (!g.discoverServices()) finish("ASSESSMENT_DISCOVERY_NOT_QUEUED");
            } catch (RuntimeException error) { finish("ASSESSMENT_DISCOVERY_ERROR_" + error.getClass().getSimpleName()); }
        }
    }
    private void assessmentServices(long token, BluetoothGatt g, int status) {
        if (!current(token) || g != assessmentClient || assessmentInventory) return;
        if (status != BluetoothGatt.GATT_SUCCESS) { finish("ASSESSMENT_DISCOVERY_FAILED_" + status); return; }
        try {
            GattInventory inventory = new GattInventory();
            for (BluetoothGattService svc : g.getServices()) {
                inventory.service(svc.getUuid());
                for (BluetoothGattCharacteristic c : svc.getCharacteristics()) {
                    inventory.characteristic(svc.getUuid(), c.getUuid(), c.getProperties());
                    for (BluetoothGattDescriptor d : c.getDescriptors()) inventory.descriptor(d.getUuid());
                }
            }
            assessmentInventory = true;
            log.accept("ASSESSMENT_REMOTE_" + inventory.summary());
            for (String line : inventory.lines()) log.accept(line);
            main.postDelayed(() -> requestBond(token), 5000);
        } catch (RuntimeException error) { finish("ASSESSMENT_INVENTORY_ERROR_" + error.getClass().getSimpleName()); }
    }
    private void read(long token, BluetoothDevice peer, int requestId, int offset, BluetoothGattCharacteristic characteristic) {
        if (!current(token)) return;
        if (!selected.equals(peer) || characteristic == null || characteristic.getService() == null) {
            respond(token, peer, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, offset, null); return;
        }
        String label = CompanionGattProfile.label(mode, characteristic.getService().getUuid(), characteristic.getUuid());
        byte[] raw = CompanionGattProfile.readValue(mode, label, Build.MANUFACTURER, Build.MODEL);
        if (raw == null) { respond(token, peer, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, offset, null); return; }
        reads++;
        if (CompanionGattProfile.compatibility(mode)) fixtureReads++;
        byte[] value = LocalGattReadProfile.suffix(raw, offset);
        boolean queued = respond(token, peer, requestId, value == null ? BluetoothGatt.GATT_INVALID_OFFSET : BluetoothGatt.GATT_SUCCESS, offset, value);
        if (queued && value != null) responsesQueued++;
        if (reads <= 20) log.accept("SERVER_READ target=" + label + "; responseQueued=" + queued
                + "; validOffset=" + (value != null) + "; payloadLogged=false");
    }
    private boolean isProfileCccd(BluetoothGattDescriptor descriptor) {
        BluetoothGattCharacteristic c = descriptor == null ? null : descriptor.getCharacteristic();
        return c != null && c.getService() != null
                && CompanionGattProfile.cccdMatches(mode, c.getService().getUuid(), c.getUuid(), descriptor.getUuid());
    }
    private void readDescriptor(long token, BluetoothDevice peer, int requestId, int offset, BluetoothGattDescriptor descriptor) {
        if (!current(token)) return;
        if (!selected.equals(peer) || !isProfileCccd(descriptor)) {
            respond(token, peer, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, offset, null); return;
        }
        byte[] value = LocalGattReadProfile.suffix(new byte[]{(byte)cccd,0}, offset);
        respond(token, peer, requestId, value == null ? BluetoothGatt.GATT_INVALID_OFFSET : BluetoothGatt.GATT_SUCCESS, offset, value);
        log.accept("SERVER_CCCD_READ; payloadLogged=false");
    }
    private void writeDescriptor(long token, BluetoothDevice peer, int requestId, BluetoothGattDescriptor descriptor,
                                 boolean responseNeeded, int offset, int decoded) {
        if (!current(token)) return;
        if (!selected.equals(peer) || !isProfileCccd(descriptor) || decoded < 0) {
            deny(token, peer, requestId, offset, responseNeeded); return;
        }
        if (responseNeeded && !respond(token, peer, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)) {
            log.accept("SERVER_CCCD_RESPONSE_FAILED"); return;
        }
        cccd = decoded; cccdWrites++;
        log.accept("SERVER_CCCD_WRITE enabled=" + (cccd == 1) + "; notificationSent=false");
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
        if (bondStarted) systemBond.stop();
        log.accept("SERVER_SUMMARY result=" + result + "; profile=" + mode + "; servicesRegistered=" + servicesRegistered
                + "; fixtureReads=" + fixtureReads + "; cccdWrites=" + cccdWrites + "; systemBondAttempted=" + bondStarted
                + "; registered=" + registered
                + "; connectQueued=" + connectQueued + "; linkObserved=" + connected
                + "; reads=" + reads + "; responsesQueued=" + responsesQueued + "; deniedWrites=" + deniedWrites
                + "; sessionDurationMs=" + (now - started) + "; connectedDurationMs=" + (connectedAt == 0 ? 0 : now - connectedAt)
                + "; systemBondState=" + bond + "; discoveryRequestsVisible=false; bootstrap=UNVERIFIED; watchReady=false; applicationPayloadWrites=false");
        if (mode == CompanionGattProfile.Mode.COMPANION_ASSESSMENT) {
            log.accept(CompanionAssessment.report(registered, connected, assessmentClientConnected, assessmentInventory,
                    reads, cccdWrites, bondStarted, bond));
        }
        BluetoothGatt client = assessmentClient; assessmentClient = null;
        BluetoothGattServer old = server; BluetoothDevice peer = selected;
        server = null; selected = null; ++epoch; main.removeCallbacksAndMessages(null);
        if (client != null) {
            try { client.disconnect(); } catch (RuntimeException ignored) {}
            try { client.close(); } catch (RuntimeException ignored) {}
        }
        if (old != null) {
            try { old.cancelConnection(peer); } catch (RuntimeException ignored) {}
            try { old.clearServices(); } catch (RuntimeException ignored) {}
            try { old.close(); } catch (RuntimeException ignored) {}
        }
    }
}
