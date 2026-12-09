package dev.applewatchandroid.bridge;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.*;

/** User permission and presentation only; SDK resources belong to the transport. */
public final class NativeProbeActivity extends Activity {
    private static final String[] PERMISSIONS = {Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT};
    private NativeWatchTransport transport;
    private CompanionAssociationProbe association;
    private boolean legacyOnly;
    private WatchIpIngressProbe ingress;
    private long ingressEpoch;
    private LinearLayout peers;
    private TextView output;
    private final StringBuilder report = new StringBuilder();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24, 24, 24, 24);
        scroll.addView(layout);
        setContentView(scroll);
        TextView info = new TextView(this);
        info.setText("Stock Android · Discovery, GATT inventory and optional notification observation. Select only your own Watch. No application payload writes.");
        layout.addView(info);
        Button ipControl = new Button(this); ipControl.setText("Run advanced IP validation (ANT-12)"); layout.addView(ipControl);
        ipControl.setOnClickListener(v -> {
            if (association.active()) { log("ASSOCIATION_PENDING; finish system chooser first"); return; }
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Run local IP controls?")
                    .setMessage("Checks network availability without recording addresses, local IPv4/IPv6 TCP and UDP loopback, and temporary public IPsec resources, synthetic local protected UDP delivery and plaintext controls. No Watch traffic, remote connections, VPN, credentials or pairing changes.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Check", (dialog, which) -> {
                        transport.stop();
                        ipControl.setEnabled(false);
                        new Thread(() -> {
                            String result;
                            try { result = StockIpCapabilityProbe.run(getApplicationContext()); }
                            catch (RuntimeException | LinkageError error) { result = "IP_CONTROL_ERROR type=" + error.getClass().getSimpleName() + "; watchReady=false"; }
                            final String message = result;
                            runOnUiThread(() -> { if (!isDestroyed()) { log(message); ipControl.setEnabled(true); } });
                        }, "stock-ip-control").start();
                    }).show();
        });
        Button isolation = new Button(this); isolation.setText("Record Watch isolation test (ANT-12)"); layout.addView(isolation);
        isolation.setOnClickListener(v -> {
            if (association.active()) { log("ASSOCIATION_PENDING; finish system chooser first"); return; }
            transport.stop();
            WatchIsolationChecklist.show(this, this::log);
        });
        Button ingressButton = new Button(this); ingressButton.setText("Observe Watch IP ingress (ANT-13)"); layout.addView(ingressButton);
        ingressButton.setOnClickListener(v -> {
            if (association.active()) { log("ASSOCIATION_PENDING; finish system chooser first"); return; }
            EditText address = new EditText(this);
            address.setHint("Private IPv4 of your own Watch");
            address.setSingleLine(true);
            address.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Receive-only Watch observation")
                    .setMessage("Use the IPv4 address of your own Watch from trusted Wi-Fi settings or your router. For 45 seconds the app listens on available local IKE UDP sockets, filters to that address, and reports only counts. Keep this screen open. No responses, identity changes, authentication, or pairing. A missing packet is inconclusive.")
                    .setView(address)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Observe", (dialog, which) -> {
                        stopIngress();
                        transport.stop();
                        final long epoch = ++ingressEpoch;
                        try {
                            ingress = new WatchIpIngressProbe(this, address.getText().toString(),
                                    line -> runOnUiThread(() -> {
                                        if (!isDestroyed() && ingressEpoch == epoch) log(line);
                                    }));
                            ingress.start();
                        } catch (Exception error) {
                            log("WATCH_INGRESS_INVALID_PEER; use a private IPv4 address");
                        }
                    }).show();
        });
        Button ingressStop = new Button(this); ingressStop.setText("Stop Watch IP observation"); layout.addView(ingressStop);
        ingressStop.setOnClickListener(v -> { stopIngress(); log("WATCH_INGRESS_STOPPED; watchReady=false"); });
        Button coreCheck = new Button(this); coreCheck.setText("Run offline pairing core check"); layout.addView(coreCheck);
        coreCheck.setOnClickListener(v -> {
            coreCheck.setEnabled(false);
            new Thread(() -> {
                String result;
                try { result = PairingCoreCheck.run().report(); }
                catch (RuntimeException | LinkageError error) { result = "LOCAL_CORE_CHECK result=ERROR; type=" + error.getClass().getSimpleName() + "; watchReady=false"; }
                final String message = result;
                runOnUiThread(() -> { if (!isDestroyed()) { log(message); coreCheck.setEnabled(true); } });
            }, "offline-pairing-core-check").start();
        });
        Button localCoc = new Button(this); localCoc.setText("Check local LE CoC allocation"); layout.addView(localCoc);
        localCoc.setOnClickListener(v -> {
            if (association.active()) { log("ASSOCIATION_PENDING; finish system chooser first"); return; }
            if (!permitted()) { log("LOCAL_COC_SUMMARY result=PERMISSION_DENIED; watchReady=false"); return; }
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Check local LE CoC allocation?")
                    .setMessage("Opens and immediately closes a secure local Bluetooth server socket. No selected peer, advertising, accepted connections, bond request or application messages. This is not an Apple Watch pairing test.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Check", (dialog, which) -> {
                        transport.stop();
                        localCoc.setEnabled(false);
                        new Thread(() -> {
                            String result = LocalCocAllocationProbe.run(getApplicationContext());
                            runOnUiThread(() -> {
                                if (!isDestroyed()) { log(result); localCoc.setEnabled(true); }
                            });
                        }, "local-coc-allocation").start();
                    }).show();
        });
        Button peerControl = new Button(this); peerControl.setText("Open LE CoC peer control (two phones)"); layout.addView(peerControl);
        peerControl.setOnClickListener(v -> {
            if (association.active()) { log("ASSOCIATION_PENDING; finish system chooser first"); return; }
            transport.stop();
            startActivity(new android.content.Intent(this, CocPeerControlActivity.class));
        });
        Button scan = new Button(this); scan.setText("Scan for 15 seconds"); layout.addView(scan);
        scan.setOnClickListener(v -> requestScan(false));
        Button legacy = new Button(this); legacy.setText("Scan legacy advertisements only"); layout.addView(legacy);
        legacy.setOnClickListener(v -> requestScan(true));
        Button stop = new Button(this); stop.setText("Stop observation / disconnect"); layout.addView(stop);
        stop.setOnClickListener(v -> transport.stop());
        peers = new LinearLayout(this); peers.setOrientation(LinearLayout.VERTICAL); layout.addView(peers);
        Button share = new Button(this); share.setText("Share redacted report"); layout.addView(share);
        share.setOnClickListener(v -> {
            android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_SEND);
            intent.setType("text/plain"); intent.putExtra(android.content.Intent.EXTRA_TEXT, report.toString());
            startActivity(android.content.Intent.createChooser(intent, "Share report"));
        });
        Button savedAssociation = new Button(this); savedAssociation.setText("Inspect saved Companion associations"); layout.addView(savedAssociation);
        output = new TextView(this); output.setTextIsSelectable(true); layout.addView(output);
        association = new CompanionAssociationProbe(this, this::log);
        savedAssociation.setOnClickListener(v -> association.inspectSaved());
        transport = new AndroidStockWatchTransport(this, new NativeWatchTransport.Observer() {
            @Override public void onCandidatesCleared() { peers.removeAllViews(); }
            @Override public void onCandidate(NativeWatchTransport.Candidate candidate) {
                Button choose = new Button(NativeProbeActivity.this);
                choose.setText(candidate.label());
                choose.setEnabled(candidate.connectable());
                peers.addView(choose);
                choose.setOnClickListener(v -> transport.inspect(candidate.id()));
                Button hold = new Button(NativeProbeActivity.this);
                hold.setText("Hold BLE link — 45 seconds");
                hold.setEnabled(candidate.connectable());
                peers.addView(hold);
                hold.setOnClickListener(v -> transport.inspectLinkHold(candidate.id()));
                Button dynamic = new Button(NativeProbeActivity.this);
                dynamic.setText("Observe GATT service changes — 60 seconds");
                dynamic.setEnabled(candidate.connectable());
                peers.addView(dynamic);
                dynamic.setOnClickListener(v -> new android.app.AlertDialog.Builder(NativeProbeActivity.this)
                        .setTitle("Observe public GATT topology?")
                        .setMessage("Own Watch only. Hold the BLE link for up to 60 seconds, observe service-change callbacks and request bounded service rediscovery. No attribute value reads, writes, pairing request or protocol messages. Cancel unexpected prompts. Wait for DYNAMIC_SUMMARY.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Observe", (dialog, which) -> transport.inspectDynamicServices(candidate.id()))
                        .show());
                Button standard = new Button(NativeProbeActivity.this);
                standard.setText("Read standard GATT controls");
                standard.setEnabled(candidate.connectable());
                peers.addView(standard);
                standard.setOnClickListener(v -> confirmRead(() -> transport.inspectStandardReads(candidate.id())));
                Button server = new Button(NativeProbeActivity.this);
                server.setText("Observe local GATT server");
                server.setEnabled(candidate.connectable());
                peers.addView(server);
                server.setOnClickListener(v -> new android.app.AlertDialog.Builder(NativeProbeActivity.this)
                        .setTitle("Observe Watch-initiated standard GATT reads?")
                        .setMessage("Only your own unpaired Watch. The phone hosts a temporary read-only Device Information service, returning its real manufacturer and model to the selected peer only. No advertising, Apple identity, bond request or private protocol. Cancel unexpected prompts. Wait for SERVER_SUMMARY.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Observe", (dialog, which) -> transport.inspectLocalGattServer(candidate.id(), CompanionGattProfile.Mode.STANDARD_DIS))
                        .show());
                for (CompanionGattProfile.Mode mode : new CompanionGattProfile.Mode[]{
                        CompanionGattProfile.Mode.COMPATIBILITY_PROFILE, CompanionGattProfile.Mode.COMPATIBILITY_WITH_SYSTEM_BOND,
                        CompanionGattProfile.Mode.COMPANION_ASSESSMENT}) {
                    boolean assessment = mode == CompanionGattProfile.Mode.COMPANION_ASSESSMENT;
                    boolean withBond = mode == CompanionGattProfile.Mode.COMPATIBILITY_WITH_SYSTEM_BOND || assessment;
                    Button compat = new Button(NativeProbeActivity.this);
                    compat.setText(assessment ? "Evaluate companion pairing prerequisites" : withBond ? "Test upstream profile + Android bond" : "Test upstream GATT compatibility profile");
                    compat.setEnabled(candidate.connectable());
                    peers.addView(compat);
                    compat.setOnClickListener(v -> new android.app.AlertDialog.Builder(NativeProbeActivity.this)
                            .setTitle("Upstream compatibility fixture")
                            .setMessage("Own unpaired Watch only. Exposes generic iPhone metadata and static FE25 attribute from upstream, only to the selected peer. Does not authenticate as an iPhone. No advertising, private credentials or pairing messages. "
                                    + (assessment ? "The phone also opens a GATT client and inventories remote services. After successful inventory plus 5 seconds, one ordinary Android bond is requested. " : "")
                                    + (withBond ? "A system bond may persist; confirm expected prompts yourself. Stop ends observation, not OS pairing." : "No bond request.")
                                    + " Wait for SERVER_SUMMARY.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Run test", (dialog, which) -> transport.inspectLocalGattServer(candidate.id(), mode))
                            .show());
                }
                Button companion = new Button(NativeProbeActivity.this);
                companion.setText("Assess Android Watch association");
                companion.setEnabled(candidate.connectable());
                peers.addView(companion);
                companion.setOnClickListener(v -> new android.app.AlertDialog.Builder(NativeProbeActivity.this)
                        .setTitle("Android Companion association only")
                        .setMessage("Select only your own Watch. Android will ask for approval and may grant the Watch profile's permissions and retain an association. This test does not use contact, call, notification or health data, request Bluetooth bonding, or authenticate as an iPhone. You can remove the app association in Android settings. Cancel if the peer or permissions are unexpected.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Open system chooser", (dialog, which) -> transport.inspectCompanionAssociation(candidate.id(), association))
                        .show());
                Button bond = new Button(NativeProbeActivity.this);
                bond.setText("Test Android system bonding (optional)");
                bond.setEnabled(candidate.connectable());
                peers.addView(bond);
                bond.setOnClickListener(v -> new android.app.AlertDialog.Builder(NativeProbeActivity.this)
                        .setTitle("Try ordinary Android Bluetooth bonding?")
                        .setMessage("Only use your own unpaired Watch. This requests normal Android pairing and can leave a saved system bond. Confirm only expected system prompts yourself. No Apple pairing or key import. Stop ends observation, not the OS pairing request. If needed, forget the device manually in Bluetooth Settings.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Request system bond", (dialog, which) -> transport.inspectSystemBond(candidate.id()))
                        .show());
                for (AppleGattEndpoint endpoint : AppleGattEndpoint.values()) {
                    Button read = new Button(NativeProbeActivity.this);
                    read.setText("Read " + endpoint + " descriptors");
                    read.setEnabled(candidate.connectable());
                    peers.addView(read);
                    read.setOnClickListener(v -> confirmRead(() -> transport.inspectEndpointReads(candidate.id(), endpoint)));
                    Button notify = new Button(NativeProbeActivity.this);
                    notify.setText("Observe " + endpoint + " notifications");
                    notify.setEnabled(candidate.connectable());
                    peers.addView(notify);
                    notify.setOnClickListener(v -> new android.app.AlertDialog.Builder(NativeProbeActivity.this)
                            .setTitle("Optional notification probe")
                            .setMessage("Only the standard notification descriptor will be written. Android may request a Bluetooth bond; cancel any unexpected pairing prompt. No application data is sent or recorded. Allow up to 35 seconds for the descriptor callback, then observe for 30 seconds. Wait for NOTIFY_SUMMARY before sharing.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Observe", (dialog, which) -> transport.inspectNotifications(candidate.id(), endpoint))
                            .show());
                }
            }
            @Override public void onReport(String line) { log(line); }
        });
        log("milestone=ANT-13; probeVersion=0.5.1; SDK=" + android.os.Build.VERSION.SDK_INT + "; watchReady=false; pairing=NOT_IMPLEMENTED");
    }
    private void confirmRead(Runnable action) {
        new android.app.AlertDialog.Builder(this).setTitle("Read-only GATT controls")
                .setMessage("No application messages or writes. Android may request a bond for protected attributes; cancel unexpected prompts. Wait for CONTROL_SUMMARY.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Read", (dialog, which) -> action.run()).show();
    }
    private boolean permitted() {
        for (String p : PERMISSIONS) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }
    private void requestScan(boolean legacyOnly) {
        if (association.active()) { log("ASSOCIATION_PENDING; finish system chooser first"); return; }
        this.legacyOnly = legacyOnly;
        if (!permitted()) { requestPermissions(PERMISSIONS, 1); return; }
        startScan();
    }
    private void startScan() {
        report.setLength(0);
        transport.scan(legacyOnly);
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] results) {
        super.onRequestPermissionsResult(code, p, results);
        if (code == 1) { if (permitted()) startScan(); else log("PERMISSION_DENIED"); }
    }
    private void log(String line) {
        if (report.length() > 20000) return;
        report.append(line).append('\n'); output.setText(report.toString());
    }
    private void stopIngress() {
        ingressEpoch++;
        if (ingress != null) { ingress.close(); ingress = null; }
    }
    @Override protected void onStop() {
        stopIngress();
        // Android's own pairing dialog may temporarily cover the activity.
        // Keep only the bounded bond observer alive; all other operations stop.
        if (!transport.systemBondObservationActive()) transport.stop();
        super.onStop();
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CompanionAssociationProbe.REQUEST_CODE) association.activityResult(resultCode);
    }
    @Override protected void onDestroy() { stopIngress(); association.close(); transport.close(); super.onDestroy(); }
}
