package dev.applewatchandroid.bridge;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.*;
import java.security.SecureRandom;
import java.util.ArrayList;

/** Foreground-only synthetic control. The local endpoint is not part of the shared report. */
@SuppressLint("MissingPermission")
public final class CocPeerControlActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayList<BluetoothDevice> devices = new ArrayList<>();
    private final StringBuilder report = new StringBuilder();
    private Spinner peers;
    private TextView endpoint, output;
    private EditText psm, code;
    private Button load, server, client;
    private BluetoothAdapter adapter;
    private CocPeerControl running;
    private long epoch;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24,24,24,24); scroll.addView(layout); setContentView(scroll);
        TextView info = new TextView(this);
        info.setText("ANT-09C: two consenting Android test phones only. Pair them in Android Settings first. Never select Apple Watch. Use the same APK on both. Cancel unexpected system prompts.");
        layout.addView(info);
        load = button(layout,"Load bonded test phones");
        peers = new Spinner(this); layout.addView(peers);
        server = button(layout,"Start secure test server");
        endpoint = new TextView(this); endpoint.setTextIsSelectable(true); layout.addView(endpoint);
        psm = number(layout,"PSM displayed on test server");
        code = number(layout,"Test code displayed on test server");
        client = button(layout,"Connect to test server (two rounds)");
        button(layout,"Stop test").setOnClickListener(v -> cancel("USER_STOP"));
        button(layout,"Share peer control report").setOnClickListener(v -> {
            cancel("SHARE_STOP");
            Intent intent = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,report.toString());
            startActivity(Intent.createChooser(intent,"Share redacted report"));
        });
        output = new TextView(this); output.setTextIsSelectable(true); layout.addView(output);
        load.setOnClickListener(v -> reload());
        server.setOnClickListener(v -> confirm(true));
        client.setOnClickListener(v -> confirm(false));
        report("COC_PEER_CONTROL milestone=ANT-09C; androidApi=" + android.os.Build.VERSION.SDK_INT + "; watchReady=false");
    }
    private Button button(LinearLayout layout, String label) {
        Button b = new Button(this); b.setText(label); layout.addView(b); return b;
    }
    private EditText number(LinearLayout layout, String hint) {
        EditText e = new EditText(this); e.setHint(hint); e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setSaveEnabled(false); layout.addView(e); return e;
    }
    private boolean permitted() { return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED; }
    private void reload() {
        if (running != null) return;
        if (!permitted()) { requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 1); return; }
        devices.clear();
        ArrayList<String> labels = new ArrayList<>();
        try {
            BluetoothManager manager = getSystemService(BluetoothManager.class);
            adapter = manager == null ? null : manager.getAdapter();
            if (adapter != null && adapter.isEnabled()) {
                for (BluetoothDevice d : adapter.getBondedDevices()) {
                    if (!CocPeerControl.eligible(d)) continue;
                    devices.add(d);
                    labels.add("Phone " + devices.size() + " — " + (d.getName() == null ? "unnamed" : d.getName()));
                }
            }
        } catch (RuntimeException error) {
            devices.clear(); labels.clear(); report("COC_PEER_LIST_ERROR type=" + error.getClass().getSimpleName());
        }
        peers.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels));
        report("COC_PEER_LIST eligiblePhones=" + devices.size());
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode,permissions,results);
        if (requestCode == 1 && permitted()) reload();
    }
    private void confirm(boolean host) {
        int position = peers.getSelectedItemPosition();
        if (running != null || !permitted() || adapter == null || position < 0 || position >= devices.size()) {
            report("COC_PEER_NOT_STARTED selectBondedTestPhone=true"); return;
        }
        BluetoothDevice target = devices.get(position);
        int selectedPsm = 0, selectedCode;
        try {
            if (host) selectedCode = 10000000 + new SecureRandom().nextInt(90000000);
            else {
                selectedPsm = Integer.parseInt(psm.getText().toString());
                selectedCode = Integer.parseInt(code.getText().toString());
                if (!CocControlFrames.validPsm(selectedPsm) || selectedCode < 10000000 || selectedCode > 99999999)
                    throw new NumberFormatException();
            }
        } catch (NumberFormatException error) {
            report("COC_PEER_NOT_STARTED invalidTestEndpoint=true"); return;
        }
        final int port = selectedPsm, token = selectedCode;
        new AlertDialog.Builder(this).setTitle("Run standard phone-to-phone test?")
                .setMessage("Confirm that the selected phone belongs to you or its owner consents, runs this same APK and is not an Apple Watch. Only synthetic data, two connections, no automatic bonding. Keep both screens open.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Run",(d,w) -> start(target,host,port,token)).show();
    }
    private void start(BluetoothDevice target, boolean host, int port, int codeValue) {
        if (running != null) return;
        long trial = ++epoch;
        setBusy(true);
        endpoint.setText("");
        running = new CocPeerControl(adapter,target,host,port,codeValue,
            value -> main.post(() -> { if (trial == epoch && running != null) endpoint.setText(value); }),
            value -> main.post(() -> {
                if (trial != epoch || running == null) return;
                running = null; main.removeCallbacksAndMessages(null); endpoint.setText("");
                report(value); setBusy(false);
            }));
        CocPeerControl control = running;
        main.postDelayed(() -> { if (trial == epoch) cancel("DEADLINE"); },90000);
        new Thread(control::run,"neutral-coc-control").start();
    }
    private void setBusy(boolean busy) {
        load.setEnabled(!busy); peers.setEnabled(!busy); server.setEnabled(!busy);
        client.setEnabled(!busy); psm.setEnabled(!busy); code.setEnabled(!busy);
    }
    private void cancel(String reason) {
        if (running == null) return;
        CocPeerControl current = running; running = null; ++epoch;
        main.removeCallbacksAndMessages(null); endpoint.setText(""); setBusy(false);
        current.close(); report(current.report(reason));
    }
    private void report(String line) {
        if (report.length() > 16000) return;
        report.append(line).append('\n'); output.setText(report.toString());
    }
    @Override protected void onStop() { cancel("LIFECYCLE_STOP"); super.onStop(); }
    @Override protected void onDestroy() { cancel("DESTROYED"); super.onDestroy(); }
}
