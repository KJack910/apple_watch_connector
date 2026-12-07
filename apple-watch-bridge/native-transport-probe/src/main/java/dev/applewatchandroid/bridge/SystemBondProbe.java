package dev.applewatchandroid.bridge;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.function.Consumer;

/** Opt-in public Android bonding experiment, one selected owner-controlled peer.
 * No PIN interception, OOB keys, pairing confirmation, retries or bond removal.
 * The OS can continue its pairing UI after observation ends. */
@SuppressLint("MissingPermission")
final class SystemBondProbe {
    private static final long DEADLINE_MS = 60000, POLL_MS = 250;
    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Consumer<String> log;
    private BluetoothDevice device;
    private boolean registered;
    private long started;
    private int last = -1;
    private boolean requested, queued;
    private SystemBondEvidence evidence;
    SystemBondProbe(Context context, Consumer<String> log) {
        this.context = context.getApplicationContext();
        this.log = log;
    }
    boolean active() { return device != null; }
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context ctx, Intent intent) {
            if (!active() || !BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(intent.getAction())) return;
            BluetoothDevice peer = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
            if (!device.equals(peer)) return;
            // Do not trust extras as proof: query the actual system state.
            check("BROADCAST");
        }
    };
    void start(BluetoothDevice selected) {
        if (active()) return;
        device = selected; started = SystemClock.elapsedRealtime();
        last = -1; requested = false; queued = false; evidence = new SystemBondEvidence();
        try {
            int initial = device.getBondState();
            log.accept("SYSTEM_BOND_START initial=" + SystemBondEvidence.label(initial)
                    + "; watchReady=false; ApplePairing=UNVERIFIED");
            if (initial != BluetoothDevice.BOND_NONE) {
                finish(initial == BluetoothDevice.BOND_BONDED ? "ALREADY_BONDED_NO_REQUEST" : "INITIAL_STATE_NOT_NONE", initial);
                return;
            }
            // Bluetooth broadcasts may originate in a privileged non-system-UID process.
            // Filter by selected peer and independently query getBondState().
            context.registerReceiver(receiver, new IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED),
                    Context.RECEIVER_EXPORTED);
            registered = true;
            requested = true;
            queued = device.createBond();
            log.accept("SYSTEM_BOND_REQUEST queued=" + queued + "; userConfirmationManagedByAndroid=true");
            if (!queued) { finish("REQUEST_NOT_QUEUED", device.getBondState()); return; }
            check("INITIAL_POLL");
            if (active()) handler.postDelayed(poll, POLL_MS);
        } catch (RuntimeException e) {
            finish("REQUEST_OR_OBSERVER_ERROR_" + e.getClass().getSimpleName(), state());
        }
    }
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!active()) return;
            check("POLL");
            if (active()) handler.postDelayed(this, POLL_MS);
        }
    };
    private int state() {
        try { return device == null ? -1 : device.getBondState(); }
        catch (RuntimeException ignored) { return -1; }
    }
    private void check(String source) {
        if (!active()) return;
        int now = state();
        if (now == -1) { finish("STATE_QUERY_FAILED", now); return; }
        if (now != last) {
            last = now;
            log.accept("SYSTEM_BOND_STATE state=" + SystemBondEvidence.label(now)
                    + "; elapsedMs=" + (SystemClock.elapsedRealtime() - started) + "; source=" + source);
        }
        String outcome = evidence.observe(now);
        if (outcome != null) { finish(outcome, now); return; }
        if (SystemClock.elapsedRealtime() - started >= DEADLINE_MS) finish(evidence.deadline(now), now);
    }
    void stop() {
        if (active()) finish("OBSERVATION_STOPPED", state());
    }
    private void finish(String outcome, int finalState) {
        if (!active()) return;
        long duration = SystemClock.elapsedRealtime() - started;
        handler.removeCallbacksAndMessages(null);
        if (registered) {
            try { context.unregisterReceiver(receiver); } catch (RuntimeException ignored) {}
            registered = false;
        }
        device = null;
        log.accept("SYSTEM_BOND_SUMMARY result=" + outcome + "; requested=" + requested
                + "; queued=" + queued + "; sawBonding=" + evidence.sawBonding()
                + "; finalState=" + SystemBondEvidence.label(finalState) + "; elapsedMs=" + duration
                + "; ApplePairing=UNVERIFIED; watchReady=false; osPairingMayContinue="
                + (requested && finalState != BluetoothDevice.BOND_BONDED)
                + "; applicationPayloadWrites=false");
    }
}
