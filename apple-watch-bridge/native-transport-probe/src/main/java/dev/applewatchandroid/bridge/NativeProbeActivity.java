package dev.applewatchandroid.bridge;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.widget.*;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

/** Foreground, read-only discovery probe. Does not pair, write attributes or change adapter state. */
@SuppressLint("MissingPermission") // Every entry point checks permissions; revoked grants fail closed.
public final class NativeProbeActivity extends Activity {
    private static final String[] PERMISSIONS = {Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT};
    private static final ParcelUuid FE25 = ParcelUuid.fromString("0000fe25-0000-1000-8000-00805f9b34fb");
    private static final long SCAN_MS = 15000, LINK_MS = 20000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ProbeEvidence evidence = new ProbeEvidence();
    private final Map<BluetoothDevice, String> candidates = new LinkedHashMap<>();
    private boolean legacyOnly;
    private BluetoothLeScanner scanner;
    private ScanCallback scanCallback;
    private BluetoothGatt link;
    private LinearLayout peers;
    private TextView output;
    private final StringBuilder report = new StringBuilder();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24, 24, 24, 24);
        scroll.addView(layout);
        setContentView(scroll);
        TextView info = new TextView(this);
        info.setText("Stock Android · Discovery and GATT inventory only. Select your own Watch. No pairing or writes.");
        layout.addView(info);
        Button scan = new Button(this); scan.setText("Scan for 15 seconds"); layout.addView(scan);
        scan.setOnClickListener(v -> requestScan(false));
        Button legacy = new Button(this); legacy.setText("Scan legacy advertisements only"); layout.addView(legacy);
        legacy.setOnClickListener(v -> requestScan(true));
        Button stop = new Button(this); stop.setText("Stop / disconnect"); layout.addView(stop);
        stop.setOnClickListener(v -> stopAll());
        peers = new LinearLayout(this); peers.setOrientation(LinearLayout.VERTICAL); layout.addView(peers);
        Button share = new Button(this); share.setText("Share redacted report"); layout.addView(share);
        share.setOnClickListener(v -> {
            android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_SEND);
            intent.setType("text/plain"); intent.putExtra(android.content.Intent.EXTRA_TEXT, report.toString());
            startActivity(android.content.Intent.createChooser(intent, "Share report"));
        });
        output = new TextView(this); output.setTextIsSelectable(true); layout.addView(output);
        log("SDK=" + android.os.Build.VERSION.SDK_INT + "; watchReady=false; pairing=NOT_IMPLEMENTED");
    }
    private boolean permitted() {
        for (String p : PERMISSIONS) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }
    private void requestScan(boolean legacyOnly) {
        this.legacyOnly = legacyOnly;
        if (!permitted()) { requestPermissions(PERMISSIONS, 1); return; }
        startScan();
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] results) {
        super.onRequestPermissionsResult(code, p, results);
        if (code == 1) { if (permitted()) startScan(); else log("PERMISSION_DENIED"); }
    }
    private void log(String line) {
        if (report.length() > 20000) return;
        report.append(line).append('\n'); output.setText(report.toString());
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
    private void stopAll() {
        evidence.begin(ProbeEvidence.Stage.STOPPED); main.removeCallbacksAndMessages(null);
        stopScan(); releaseLink(); candidates.clear(); peers.removeAllViews(); log("STOPPED; watchReady=false");
    }
    private void startScan() {
        stopAll();
        report.setLength(0);
        log("ANT-02; SDK=" + android.os.Build.VERSION.SDK_INT + "; watchReady=false");
        long token = evidence.begin(ProbeEvidence.Stage.SCANNING);
        try {
            BluetoothManager manager = getSystemService(BluetoothManager.class);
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
        candidates.put(device, label);
        evidence.advance(token, ProbeEvidence.Stage.CANDIDATE);
        log(label + " · RSSI=" + result.getRssi() + " · connectable=" + result.isConnectable());
        Button choose = new Button(this); choose.setText(label); peers.addView(choose);
        choose.setOnClickListener(v -> connect(device));
    }
    private void connect(BluetoothDevice device) {
        if (!permitted() || !candidates.containsKey(device)) return;
        stopAll(); long token = evidence.begin(ProbeEvidence.Stage.CONNECTING);
        log("CONNECTING selected candidate");
        try {
            link = device.connectGatt(this, false, new BluetoothGattCallback() {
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
        stopScan(); releaseLink(); candidates.clear(); peers.removeAllViews(); log(reason + "; watchReady=false");
    }
    @Override protected void onStop() { stopAll(); super.onStop(); }
}
