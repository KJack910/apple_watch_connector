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

/** Stock Android adapter. Owns the SDK resources; never performs pairing or attribute writes. */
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
    private int nextCandidateId = 1;
    private boolean closed;
    private BluetoothLeScanner scanner;
    private ScanCallback scanCallback;
    private BluetoothGatt link;
    AndroidStockWatchTransport(Context context, Observer observer) {
        this.context = context.getApplicationContext();
        this.observer = observer;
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
        if (old != null) {
            try { old.disconnect(); } catch (RuntimeException ignored) { }
            try { old.close(); } catch (RuntimeException ignored) { }
        }
    }
    @Override public void stop() {
        evidence.begin(ProbeEvidence.Stage.STOPPED); main.removeCallbacksAndMessages(null);
        stopScan(); releaseLink(); candidates.clear(); observer.onCandidatesCleared(); log("STOPPED; watchReady=false");
    }
    @Override public void scan(boolean legacyOnly) {
        stop();
        if (closed) return;
        log("ANT-03; SDK=" + android.os.Build.VERSION.SDK_INT + "; watchReady=false");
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
    @Override public void inspect(int candidateId) {
        if (closed || !permitted()) return;
        BluetoothDevice device = null;
        Candidate selected = null;
        for (var entry : candidates.entrySet()) {
            if (entry.getValue().id() == candidateId) { device = entry.getKey(); selected = entry.getValue(); break; }
        }
        if (device == null || !selected.connectable()) { log("CANDIDATE_UNAVAILABLE_OR_NOT_CONNECTABLE"); return; }
        stop(); long token = evidence.begin(ProbeEvidence.Stage.CONNECTING);
        log("CONNECTING selected candidate");
        try {
            link = device.connectGatt(context, false, new BluetoothGattCallback() {
                @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
                    main.post(() -> {
                        if (!evidence.current(token) || g != link) return;
                        if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
                            fail(token, "LINK_FAILED status=" + status + " state=" + state); return;
                        }
                        if (state == BluetoothProfile.STATE_CONNECTED && evidence.advance(token, ProbeEvidence.Stage.BLE_LINK)) {
                            log("BLE_LINK (not paired)");
                            try { if (!g.discoverServices()) fail(token, "DISCOVERY_NOT_QUEUED"); }
                            catch (RuntimeException e) { fail(token, "DISCOVERY_ERROR " + e.getClass().getSimpleName()); }
                        }
                    });
                }
                @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
                    main.post(() -> inventory(token, g, status));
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
            if (!evidence.advance(token, ProbeEvidence.Stage.GATT_INVENTORY)) return;
            GattInventory inventory = new GattInventory();
            for (BluetoothGattService service : g.getServices()) {
                inventory.service(service.getUuid());
                for (BluetoothGattCharacteristic c : service.getCharacteristics()) {
                    inventory.characteristic(service.getUuid(), c.getUuid(), c.getProperties());
                    for (BluetoothGattDescriptor d : c.getDescriptors()) inventory.descriptor(d.getUuid());
                }
            }
            log(inventory.summary());
            for (String line : inventory.lines()) log(line);
            log("INVENTORY_ONLY; no attribute values read or written; fixed CID unavailable via public SDK");
            main.removeCallbacksAndMessages(null);
            releaseLink();
        } catch (RuntimeException e) { fail(token, "INVENTORY_ERROR " + e.getClass().getSimpleName()); }
    }
    private void fail(long token, String reason) {
        if (!evidence.current(token)) return;
        evidence.begin(ProbeEvidence.Stage.FAILED); main.removeCallbacksAndMessages(null);
        stopScan(); releaseLink(); candidates.clear(); observer.onCandidatesCleared(); log(reason + "; watchReady=false");
    }
}
