package dev.applewatchandroid.bridge;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

/** Stock Android adapter. Owns the SDK resources; only initiates ordinary Android bonding in an explicitly selected diagnostic; never sends application payloads. */
@SuppressLint("MissingPermission")
final class AndroidStockWatchTransport implements NativeWatchTransport {
    private static final String[] PERMISSIONS = {Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT};
    private static final ParcelUuid FE25 = ParcelUuid.fromString("0000fe25-0000-1000-8000-00805f9b34fb");
    private static final long SCAN_MS = 15000, LINK_MS = 20000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ProbeEvidence evidence = new ProbeEvidence();
    private final Map<BluetoothDevice, Candidate> candidates = new LinkedHashMap<>();
    private final Context context;
    private final Observer observer;
    private final SystemBondProbe systemBond;
    private final LocalGattServerProbe localGattServer;
    private int nextCandidateId = 1;
    private boolean closed;
    private BluetoothLeScanner scanner;
    private ScanCallback scanCallback;
    private BluetoothGatt link;
    private AppleGattEndpoint notificationEndpoint;
    private BluetoothGattDescriptor pendingCccd;
    private boolean subscriptionConfirmed;
    private int notificationCount;
    private long notificationBytes;
    private long cccdStartedAt;
    private int earlyNotifications;
    private long cccdLatencyMs = -1;
    private enum ControlMode { LINK_HOLD, STANDARD_READS, ENDPOINT_READS, DYNAMIC_SERVICES }
    private ControlMode controlMode;
    private GattInventory dynamicPrevious;
    private int dynamicEvents, dynamicRequests, dynamicSnapshots, dynamicChanged, dynamicInconclusive;
    private boolean dynamicPending, dynamicDirty;
    private String dynamicReason;
    private AppleGattEndpoint controlEndpoint;
    private java.util.ArrayDeque<GattReadPlan.Step> readQueue = new java.util.ArrayDeque<>();
    private GattReadPlan.Step activeRead;
    private long controlStartedAt, readStartedAt;
    private int readSuccess, readFailure;
    AndroidStockWatchTransport(Context context, Observer observer) {
        this.context = context.getApplicationContext();
        this.observer = observer;
        this.systemBond = new SystemBondProbe(this.context, this::log);
        this.localGattServer = new LocalGattServerProbe(this.context, this::log, systemBond);
    }
    private boolean permitted() {
        for (String p : PERMISSIONS) if (context.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }
    private void log(String line) { observer.onReport(line); }
    @Override public void close() {
        if (closed) return;
        stop();
        closed = true;
    }
    private void stopScan() {
        BluetoothLeScanner s = scanner; ScanCallback cb = scanCallback;
        scanner = null; scanCallback = null;
        if (s != null && cb != null) try { s.stopScan(cb); } catch (RuntimeException ignored) { }
    }
    private void releaseLink() {
        BluetoothGatt old = link; link = null;
        pendingCccd = null; subscriptionConfirmed = false; notificationEndpoint = null;
        notificationCount = 0; notificationBytes = 0; cccdStartedAt = 0; earlyNotifications = 0; cccdLatencyMs = -1;
        controlMode = null; controlEndpoint = null; activeRead = null; readQueue.clear();
        dynamicPrevious = null; dynamicEvents = dynamicRequests = dynamicSnapshots = dynamicChanged = dynamicInconclusive = 0;
        dynamicPending = dynamicDirty = false; dynamicReason = null;
        controlStartedAt = 0; readStartedAt = 0; readSuccess = 0; readFailure = 0;
        if (old != null) {
            try { old.disconnect(); } catch (RuntimeException ignored) { }
            try { old.close(); } catch (RuntimeException ignored) { }
        }
    }
    @Override public void stop() {
        systemBond.stop();
        localGattServer.stop();
        if (link != null && notificationEndpoint != null) reportSubscription(link, "USER_OR_LIFECYCLE_STOP");
        if (link != null && controlMode != null) reportControl(link, "USER_OR_LIFECYCLE_STOP");
        evidence.begin(ProbeEvidence.Stage.STOPPED); main.removeCallbacksAndMessages(null);
        stopScan(); releaseLink(); candidates.clear(); observer.onCandidatesCleared(); log("STOPPED; watchReady=false");
    }
    @Override public void scan(boolean legacyOnly) {
        stop();
        if (closed) return;
        log("milestone=ANT-08A; probeVersion=0.4.7; androidRelease=" + android.os.Build.VERSION.RELEASE + "; androidApi=" + android.os.Build.VERSION.SDK_INT + "; watchReady=false; pairing=NOT_IMPLEMENTED");
        for (Capability capability : Capability.values()) log("CAPABILITY " + capability + "=" + NativeWatchTransport.availability(capability));
        long token = evidence.begin(ProbeEvidence.Stage.SCANNING);
        try {
            if (!permitted()) { fail(token, "PERMISSION_DENIED"); return; }
            BluetoothManager manager = context.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null || !adapter.isEnabled()) { fail(token, "BLUETOOTH_UNAVAILABLE_OR_OFF"); return; }
            scanner = adapter.getBluetoothLeScanner();
            if (scanner == null) { fail(token, "SCANNER_UNAVAILABLE"); return; }
            scanCallback = new ScanCallback() {
                @Override public void onScanResult(int type, ScanResult result) { main.post(() -> observe(token, result)); }
                @Override public void onBatchScanResults(List<ScanResult> results) {
                    main.post(() -> { for (ScanResult result : results) observe(token, result); });
                }
                @Override public void onScanFailed(int code) { main.post(() -> fail(token, "SCAN_FAILED status=" + code)); }
            };
            ScanSettings.Builder settings = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY);
            boolean extended = adapter.isLeExtendedAdvertisingSupported();
            if (extended && !legacyOnly) settings.setLegacy(false);
            scanner.startScan(java.util.Collections.emptyList(), settings.build(), scanCallback);
            log("SCAN_MODE extendedSupported=" + extended + "; legacyOnly=" + (!extended || legacyOnly) + "; neverForLocation=true");
            log("SCANNING (FE25 service data; no other advertisements retained)");
            main.postDelayed(() -> {
                if (!evidence.current(token)) return;
                stopScan();
                if (candidates.isEmpty()) fail(token, "NO_CANDIDATE_OBSERVED (not proof of absence)");
                else log("SCAN_COMPLETE candidates=" + candidates.size());
            }, SCAN_MS);
        } catch (RuntimeException e) { fail(token, "SCAN_ERROR " + e.getClass().getSimpleName()); }
    }
    private void observe(long token, ScanResult result) {
        if (!evidence.current(token) || scanCallback == null || !permitted() || result.getScanRecord() == null) return;
        ScanRecord record = result.getScanRecord();
        if (record.getServiceData(FE25) == null) return;
        // Reuse the exact upstream advertising parser, not a second reverse-engineered codec.
        HciCodec.WatchSetupPayload setup = HciCodec.parseWatchSetupPayload(record.getBytes());
        if (setup == null || setup.decodedIdentifier == null) return;
        int strategy = setup.decodedIdentifier.pairingStrategy;
        if (strategy < 1 || strategy > 4) return;
        if (strategy == 4 && !WatchSetupMetadataCodec.isNetworkRelayAdvertisement(setup.decodedIdentifier, setup.decodedMetadata)) return;
        BluetoothDevice device = result.getDevice();
        if (candidates.containsKey(device) || candidates.size() >= 16) return;
        String label = "Candidate " + (candidates.size()+1) + " · strategy " + strategy;
        if (setup.decodedMetadata != null && setup.decodedMetadata.productVersionMajor > 0) {
            label += " · " + setup.decodedMetadata.productType() + " · " + setup.decodedMetadata.systemVersionString();
        }
        int id = nextCandidateId++;
        candidates.put(device, new Candidate(id, label, result.getRssi(), result.isConnectable()));
        evidence.advance(token, ProbeEvidence.Stage.CANDIDATE);
        log(label + " · RSSI=" + result.getRssi() + " · connectable=" + result.isConnectable());
        observer.onCandidate(candidates.get(device));
    }
    @Override public void inspectLocalGattServer(int candidateId, CompanionGattProfile.Mode mode) {
        if (closed || !permitted() || systemBond.active() || localGattServer.active()) return;
        BluetoothDevice target = null;
        for (var entry : candidates.entrySet()) {
            if (entry.getValue().id() == candidateId && entry.getValue().connectable()) {
                target = entry.getKey(); break;
            }
        }
        if (target == null) { log("CANDIDATE_UNAVAILABLE_OR_NOT_CONNECTABLE"); return; }
        stop();
        localGattServer.start(target, mode);
    }
    @Override public void inspectCompanionAssociation(int candidateId, CompanionAssociationProbe probe) {
        if (closed || !permitted() || systemBond.active() || localGattServer.active() || probe.active()) return;
        BluetoothDevice target = null;
        for (var entry : candidates.entrySet()) {
            if (entry.getValue().id() == candidateId && entry.getValue().connectable()) {
                target = entry.getKey(); break;
            }
        }
        if (target == null) { log("CANDIDATE_UNAVAILABLE_OR_NOT_CONNECTABLE"); return; }
        stop();
        probe.start(target);
    }
    @Override public boolean systemBondObservationActive() { return systemBond.active(); }
    @Override public void inspectSystemBond(int candidateId) {
        if (closed || !permitted() || systemBond.active()) return;
        BluetoothDevice target = null;
        for (var entry : candidates.entrySet()) {
            if (entry.getValue().id() == candidateId && entry.getValue().connectable()) {
                target = entry.getKey(); break;
            }
        }
        if (target == null) { log("CANDIDATE_UNAVAILABLE_OR_NOT_CONNECTABLE"); return; }
        stop(); // No concurrent GATT or scanner operations.
        systemBond.start(target);
    }
    @Override public void inspect(int candidateId) { inspectInternal(candidateId, null, null, null); }
    @Override public void inspectNotifications(int candidateId, AppleGattEndpoint endpoint) {
        inspectInternal(candidateId, java.util.Objects.requireNonNull(endpoint), null, null);
    }
    @Override public void inspectLinkHold(int candidateId) {
        inspectInternal(candidateId, null, ControlMode.LINK_HOLD, null);
    }
    @Override public void inspectDynamicServices(int candidateId) {
        inspectInternal(candidateId, null, ControlMode.DYNAMIC_SERVICES, null);
    }
    @Override public void inspectStandardReads(int candidateId) {
        inspectInternal(candidateId, null, ControlMode.STANDARD_READS, null);
    }
    @Override public void inspectEndpointReads(int candidateId, AppleGattEndpoint endpoint) {
        inspectInternal(candidateId, null, ControlMode.ENDPOINT_READS, java.util.Objects.requireNonNull(endpoint));
    }
    private void inspectInternal(int candidateId, AppleGattEndpoint endpoint, ControlMode mode, AppleGattEndpoint readEndpoint) {
        if (closed || !permitted()) return;
        BluetoothDevice device = null;
        Candidate selected = null;
        for (var entry : candidates.entrySet()) {
            if (entry.getValue().id() == candidateId) { device = entry.getKey(); selected = entry.getValue(); break; }
        }
        if (device == null || !selected.connectable()) { log("CANDIDATE_UNAVAILABLE_OR_NOT_CONNECTABLE"); return; }
        stop(); long token = evidence.begin(ProbeEvidence.Stage.CONNECTING);
        notificationEndpoint = endpoint; controlMode = mode; controlEndpoint = readEndpoint;
        log("CONNECTING selected candidate; mode=" + (mode != null ? mode : endpoint == null ? "INVENTORY_ONLY" : endpoint)
                + "; scanRssi=" + selected.rssi());
        try {
            link = device.connectGatt(context, false, new BluetoothGattCallback() {
                @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
                    main.post(() -> {
                        if (!evidence.current(token) || g != link) return;
                        if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
                            if (notificationEndpoint != null) {
                                finishSubscription(token, g, "LINK_FAILED_status=" + status + "_state=" + state);
                            } else if (controlMode != null) {
                                finishControl(token, g, "LINK_FAILED_status=" + status + "_state=" + state);
                            } else fail(token, "LINK_FAILED status=" + status + " state=" + state);
                            return;
                        }
                        if (state == BluetoothProfile.STATE_CONNECTED && evidence.advance(token, ProbeEvidence.Stage.BLE_LINK)) {
                            log("BLE_LINK; systemBondState=" + g.getDevice().getBondState() + "; Apple pairing unverified");
                            try { if (!g.discoverServices()) fail(token, "DISCOVERY_NOT_QUEUED"); }
                            catch (RuntimeException e) { fail(token, "DISCOVERY_ERROR " + e.getClass().getSimpleName()); }
                        }
                    });
                }
                @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
                    main.post(() -> inventory(token, g, status));
                }
                @Override public void onServiceChanged(BluetoothGatt g) {
                    main.post(() -> dynamicServiceChanged(token, g));
                }
                @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic characteristic, byte[] value, int status) {
                    int length = value.length;
                    main.post(() -> readResult(token, g, characteristic, null, status, length, "NOT_DECODED"));
                }
                @Override public void onDescriptorRead(BluetoothGatt g, BluetoothGattDescriptor descriptor, int status, byte[] value) {
                    BluetoothGattCharacteristic characteristic = descriptor.getCharacteristic();
                    int length = value.length;
                    // Only the two standardized descriptor bit fields are interpreted, no raw bytes retained.
                    String decoded = "NOT_DECODED";
                    if (status == BluetoothGatt.GATT_SUCCESS && characteristic != null && characteristic.getService() != null) {
                        var step = new GattReadPlan.Step("callback", characteristic.getService().getUuid(), characteristic.getUuid(), descriptor.getUuid());
                        decoded = GattReadPlan.descriptorState(step, value);
                    }
                    String classification = decoded;
                    main.post(() -> readResult(token, g, characteristic, descriptor, status, length, classification));
                }
                @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor descriptor, int status) {
                    main.post(() -> descriptorResult(token, g, descriptor, status));
                }
                @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
                    int length = value.length;
                    main.post(() -> notification(token, g, c, length));
                }
            }, BluetoothDevice.TRANSPORT_LE);
            if (link == null) { fail(token, "CONNECT_NOT_QUEUED"); return; }
            main.postDelayed(() -> { if (evidence.current(token) && evidence.stage() != ProbeEvidence.Stage.GATT_INVENTORY) fail(token, "LINK_OR_DISCOVERY_TIMEOUT"); }, LINK_MS);
        } catch (RuntimeException e) { fail(token, "CONNECT_ERROR " + e.getClass().getSimpleName()); }
    }
    private void inventory(long token, BluetoothGatt g, int status) {
        if (!evidence.current(token) || g != link) return;
        if (status != BluetoothGatt.GATT_SUCCESS || !permitted()) { fail(token, "GATT_DISCOVERY_FAILED status=" + status); return; }
        try {
            if (controlMode == ControlMode.DYNAMIC_SERVICES && dynamicPrevious != null) {
                if (!dynamicPending) return;
                dynamicPending = false;
                GattInventory current = captureInventory(g);
                GattInventoryDiff.Result diff = GattInventoryDiff.compare(dynamicPrevious, current);
                dynamicSnapshots++;
                if (diff == GattInventoryDiff.Result.CHANGED) dynamicChanged++;
                if (diff == GattInventoryDiff.Result.INCONCLUSIVE) dynamicInconclusive++;
                log("DYNAMIC_SNAPSHOT index=" + dynamicSnapshots + "; reason=" + dynamicReason + "; comparison=" + diff);
                log(current.summary());
                if (diff != GattInventoryDiff.Result.UNCHANGED) for (String line : current.lines()) log(line);
                dynamicPrevious = current;
                if (dynamicDirty) requestDynamicDiscovery(token, g, "SERVICE_CHANGED");
                return;
            }
            if (!evidence.advance(token, ProbeEvidence.Stage.GATT_INVENTORY)) return;
            GattInventory inventory = captureInventory(g);
            if (controlMode == ControlMode.DYNAMIC_SERVICES) {
                dynamicPrevious = inventory;
                dynamicSnapshots = 1;
                if (inventory.truncated()) dynamicInconclusive++;
                log("DYNAMIC_SNAPSHOT index=1; reason=INITIAL; comparison=BASELINE");
            }
            log(inventory.summary());
            for (String line : inventory.lines()) log(line);
            main.removeCallbacksAndMessages(null);
            if (controlMode != null) {
                startControl(token, g);
            } else if (notificationEndpoint == null) {
                log("INVENTORY_ONLY; no attribute values read or written; fixed CID unavailable via public SDK");
                releaseLink();
            } else {
                startSubscription(token, g);
            }
        } catch (RuntimeException e) { fail(token, "INVENTORY_ERROR " + e.getClass().getSimpleName()); }
    }
    private GattInventory captureInventory(BluetoothGatt g) {
        GattInventory inventory = new GattInventory();
        for (BluetoothGattService service : g.getServices()) {
            inventory.service(service.getUuid());
            for (BluetoothGattCharacteristic c : service.getCharacteristics()) {
                inventory.characteristic(service.getUuid(), c.getUuid(), c.getProperties());
                for (BluetoothGattDescriptor d : c.getDescriptors()) inventory.descriptor(d.getUuid());
            }
        }
        return inventory;
    }
    private void dynamicServiceChanged(long token, BluetoothGatt g) {
        if (!evidence.current(token) || g != link || controlMode != ControlMode.DYNAMIC_SERVICES) return;
        if (dynamicEvents < Integer.MAX_VALUE) dynamicEvents++;
        if (dynamicEvents <= 8) log("DYNAMIC_SERVICE_CHANGED count=" + dynamicEvents);
        dynamicDirty = true;
        if (dynamicPrevious != null && !dynamicPending)
            requestDynamicDiscovery(token, g, "SERVICE_CHANGED");
    }
    private void requestDynamicDiscovery(long token, BluetoothGatt g, String reason) {
        if (!evidence.current(token) || g != link || controlMode != ControlMode.DYNAMIC_SERVICES ||
                dynamicPrevious == null || dynamicPending || dynamicRequests >= 4) return;
        if (!permitted()) { finishControl(token, g, "PERMISSION_DENIED"); return; }
        dynamicDirty = false;
        dynamicPending = true;
        dynamicReason = reason;
        final int request = ++dynamicRequests;
        try {
            if (!g.discoverServices()) { finishControl(token, g, "REDISCOVERY_NOT_QUEUED"); return; }
            log("DYNAMIC_DISCOVERY request=" + request + "; reason=" + reason);
            main.postDelayed(() -> {
                if (evidence.current(token) && g == link && dynamicPending && dynamicRequests == request)
                    finishControl(token, g, "REDISCOVERY_TIMEOUT");
            }, 12000);
        } catch (RuntimeException error) {
            finishControl(token, g, "REDISCOVERY_ERROR_" + error.getClass().getSimpleName());
        }
    }
    private void startControl(long token, BluetoothGatt g) {
        controlStartedAt = android.os.SystemClock.elapsedRealtime();
        log("CONTROL_START mode=" + controlMode + "; endpoint=" + controlEndpoint + "; applicationPayloadWrites=false");
        if (controlMode == ControlMode.DYNAMIC_SERVICES) {
            log("DYNAMIC_START milestone=ANT-10A; holdMs=60000; maxRediscoveries=4; applicationPayloadWrites=false");
            main.postDelayed(() -> requestDynamicDiscovery(token, g, "SCHEDULED_CHECK"), 30000);
            main.postDelayed(() -> finishControl(token, g, dynamicPending ? "DEADLINE_PENDING" : "OBSERVATION_COMPLETE"), 60000);
            if (dynamicDirty) requestDynamicDiscovery(token, g, "SERVICE_CHANGED");
            return;
        }
        if (controlMode == ControlMode.LINK_HOLD) {
            // No ATT read/write, no MTU or connection-parameter request.
            main.postDelayed(() -> finishControl(token, g, "HOLD_COMPLETE"), 45000);
            return;
        }
        readQueue.addAll(controlMode == ControlMode.STANDARD_READS
                ? GattReadPlan.standardReads() : GattReadPlan.endpointReads(controlEndpoint));
        nextRead(token, g);
    }
    private void nextRead(long token, BluetoothGatt g) {
        if (!evidence.current(token) || g != link || controlMode == null) return;
        if (!permitted()) { finishControl(token, g, "PERMISSION_DENIED"); return; }
        GattReadPlan.Step step = readQueue.poll();
        if (step == null) { finishControl(token, g, "READ_SEQUENCE_COMPLETE"); return; }
        activeRead = step;
        try {
            BluetoothGattService service = g.getService(step.service());
            BluetoothGattCharacteristic characteristic = service == null ? null : service.getCharacteristic(step.characteristic());
            BluetoothGattDescriptor descriptor = characteristic == null || step.descriptor() == null
                    ? null : characteristic.getDescriptor(step.descriptor());
            if (characteristic == null || (step.descriptor() != null && descriptor == null)
                    || (step.descriptor() == null && (characteristic.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) == 0)) {
                log("READ_SKIPPED target=" + step.label() + "; unavailable=true");
                readFailure++; activeRead = null; main.post(() -> nextRead(token, g)); return;
            }
            readStartedAt = android.os.SystemClock.elapsedRealtime();
            boolean queued = step.descriptor() == null ? g.readCharacteristic(characteristic) : g.readDescriptor(descriptor);
            log("READ_REQUEST target=" + step.label() + "; queued=" + queued);
            if (!queued) { readFailure++; finishControl(token, g, "READ_NOT_QUEUED"); return; }
            main.postDelayed(() -> {
                if (evidence.current(token) && g == link && activeRead == step) {
                    readFailure++; finishControl(token, g, "READ_CALLBACK_TIMEOUT_" + step.label());
                }
            }, 35000);
        } catch (RuntimeException error) {
            readFailure++; finishControl(token, g, "READ_ERROR_" + error.getClass().getSimpleName());
        }
    }
    private void readResult(long token, BluetoothGatt g, BluetoothGattCharacteristic characteristic,
                            BluetoothGattDescriptor descriptor, int status, int length, String classification) {
        if (!evidence.current(token) || g != link || activeRead == null || characteristic == null
                || characteristic.getService() == null) return;
        GattReadPlan.Step step = activeRead;
        if (!step.matches(characteristic.getService().getUuid(), characteristic.getUuid(),
                descriptor == null ? null : descriptor.getUuid())) {
            log("READ_CALLBACK_MISMATCH target=" + step.label() + "; status=" + status); return;
        }
        activeRead = null;
        if (status == BluetoothGatt.GATT_SUCCESS) readSuccess++; else readFailure++;
        log("READ_RESULT target=" + step.label() + "; status=" + status
                + "; elapsedMs=" + (android.os.SystemClock.elapsedRealtime() - readStartedAt)
                + "; length=" + (status == BluetoothGatt.GATT_SUCCESS ? length : -1)
                + "; descriptorState=" + classification + "; payloadLogged=false");
        if (GattReadPlan.securityStatus(status)) { finishControl(token, g, "SECURITY_REQUIRED"); return; }
        main.post(() -> nextRead(token, g));
    }
    private void finishControl(long token, BluetoothGatt g, String result) {
        if (!evidence.current(token) || g != link || controlMode == null) return;
        reportControl(g, result);
        main.removeCallbacksAndMessages(null); releaseLink();
    }
    private void reportControl(BluetoothGatt g, String result) {
        int bond = -1;
        try { if (permitted()) bond = g.getDevice().getBondState(); } catch (RuntimeException ignored) { }
        long elapsed = controlStartedAt == 0 ? -1 : android.os.SystemClock.elapsedRealtime() - controlStartedAt;
        if (controlMode == ControlMode.DYNAMIC_SERVICES) {
            log("DYNAMIC_SUMMARY milestone=ANT-10A; result=" + result + "; elapsedMs=" + elapsed
                    + "; serviceChangedEvents=" + dynamicEvents + "; rediscoveryRequests=" + dynamicRequests
                    + "; snapshots=" + dynamicSnapshots + "; changedSnapshots=" + dynamicChanged
                    + "; inconclusiveSnapshots=" + dynamicInconclusive + "; rediscoveryPending=" + dynamicPending
                    + "; unprocessedChange=" + dynamicDirty + "; systemBondState=" + bond
                    + "; endpointSupport=UNVERIFIED; applicationPayloadWrites=false; watchReady=false");
            return;
        }
        log("CONTROL_SUMMARY mode=" + controlMode + "; endpoint=" + controlEndpoint
                + "; result=" + result + "; elapsedMs=" + elapsed + "; readSuccess=" + readSuccess
                + "; readFailure=" + readFailure + "; systemBondState=" + bond
                + "; bootstrap=UNVERIFIED; watchReady=false; applicationPayloadWrites=false");
    }
    private void startSubscription(long token, BluetoothGatt g) {
        if (!evidence.current(token) || g != link || !permitted()) return;
        try {
            BluetoothGattService service = g.getService(notificationEndpoint.service);
            BluetoothGattCharacteristic c = service == null ? null : service.getCharacteristic(notificationEndpoint.characteristic);
            BluetoothGattDescriptor cccd = c == null ? null : c.getDescriptor(AppleGattEndpoint.CCCD);
            if (c == null || cccd == null || (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0) {
                finishSubscription(token, g, "ENDPOINT_OR_NOTIFY_UNAVAILABLE"); return;
            }
            boolean local = g.setCharacteristicNotification(c, true);
            log("NOTIFY_LOCAL endpoint=" + notificationEndpoint + "; registered=" + local);
            if (!local) { finishSubscription(token, g, "LOCAL_REGISTRATION_FAILED"); return; }
            pendingCccd = cccd;
            cccdStartedAt = android.os.SystemClock.elapsedRealtime();
            int queued = g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
            log("CCCD_REQUEST endpoint=" + notificationEndpoint + "; startStatus=" + queued + "; applicationPayloadWrites=false");
            if (queued != BluetoothStatusCodes.SUCCESS) { finishSubscription(token, g, "CCCD_NOT_QUEUED"); return; }
            main.postDelayed(() -> {
                if (evidence.current(token) && g == link && pendingCccd != null)
                    finishSubscription(token, g, "CCCD_CALLBACK_TIMEOUT");
            }, 35000);
        } catch (RuntimeException e) { finishSubscription(token, g, "SUBSCRIPTION_ERROR_" + e.getClass().getSimpleName()); }
    }
    private void descriptorResult(long token, BluetoothGatt g, BluetoothGattDescriptor d, int status) {
        if (!evidence.current(token) || g != link || pendingCccd == null) return;
        BluetoothGattCharacteristic expected = pendingCccd.getCharacteristic();
        BluetoothGattCharacteristic actual = d == null ? null : d.getCharacteristic();
        boolean matches = actual != null && expected != null
                && actual.getService() != null && expected.getService() != null
                && notificationEndpoint.matchesDescriptor(actual.getService().getUuid(), actual.getUuid(), d.getUuid())
                && expected.getInstanceId() == actual.getInstanceId()
                && expected.getService().getInstanceId() == actual.getService().getInstanceId();
        long elapsed = android.os.SystemClock.elapsedRealtime() - cccdStartedAt;
        log("CCCD_CALLBACK endpoint=" + notificationEndpoint + "; status=" + status
                + "; matches=" + matches + "; sameObject=" + (d == pendingCccd) + "; elapsedMs=" + elapsed);
        if (!matches) return;
        pendingCccd = null;
        cccdLatencyMs = elapsed;
        subscriptionConfirmed = status == BluetoothGatt.GATT_SUCCESS;
        log("CCCD_RESULT endpoint=" + notificationEndpoint + "; status=" + status + "; confirmed=" + subscriptionConfirmed);
        if (!subscriptionConfirmed) { finishSubscription(token, g, "CCCD_REJECTED"); return; }
        main.postDelayed(() -> finishSubscription(token, g, "OBSERVATION_COMPLETE"), 30000);
    }
    private void notification(long token, BluetoothGatt g, BluetoothGattCharacteristic c, int length) {
        if (!evidence.current(token) || g != link || notificationEndpoint == null
                || c.getService() == null || !notificationEndpoint.matches(c.getService().getUuid(), c.getUuid())) return;
        if (!subscriptionConfirmed) {
            if (pendingCccd != null && earlyNotifications < Integer.MAX_VALUE) earlyNotifications++;
            return;
        }
        if (notificationCount < Integer.MAX_VALUE) notificationCount++;
        notificationBytes += length;
        if (notificationCount <= 20) log("NOTIFICATION endpoint=" + notificationEndpoint + "; length=" + length + "; payloadLogged=false");
    }
    private void finishSubscription(long token, BluetoothGatt g, String result) {
        if (!evidence.current(token) || g != link) return;
        reportSubscription(g, result);
        main.removeCallbacksAndMessages(null);
        releaseLink();
    }
    private void reportSubscription(BluetoothGatt g, String result) {
        int bond = -1;
        try { if (permitted()) bond = g.getDevice().getBondState(); } catch (RuntimeException ignored) { }
        log("NOTIFY_SUMMARY endpoint=" + notificationEndpoint + "; result=" + result
                + "; cccdConfirmed=" + subscriptionConfirmed + "; events=" + notificationCount
                + "; earlyEvents=" + earlyNotifications + "; cccdLatencyMs=" + cccdLatencyMs + "; bytes=" + notificationBytes + "; systemBondState=" + bond
                + "; bootstrap=UNVERIFIED; watchReady=false; applicationPayloadWrites=false");
    }
    private void fail(long token, String reason) {
        if (!evidence.current(token)) return;
        if (link != null && controlMode == ControlMode.DYNAMIC_SERVICES) reportControl(link, reason);
        evidence.begin(ProbeEvidence.Stage.FAILED); main.removeCallbacksAndMessages(null);
        stopScan(); releaseLink(); candidates.clear(); observer.onCandidatesCleared(); log(reason + "; watchReady=false");
    }
}
