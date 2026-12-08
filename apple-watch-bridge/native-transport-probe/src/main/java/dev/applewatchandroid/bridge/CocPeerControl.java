package dev.applewatchandroid.bridge;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.function.Consumer;

/** Two explicitly requested sessions with a separately bonded test phone.
 * No Apple endpoint, automatic bond, hidden API or fallback. */
@SuppressLint("MissingPermission")
final class CocPeerControl implements AutoCloseable {
    private final BluetoothAdapter adapter;
    private final BluetoothDevice peer;
    private final boolean server;
    private final int inputPsm, code;
    private final Consumer<String> localEndpoint;
    private final Consumer<String> summary;
    private final SecureRandom random = new SecureRandom();
    private BluetoothServerSocket listener;
    private BluetoothSocket socket;
    private boolean closed;
    private volatile int rounds;
    private volatile String stage = "INITIAL";
    private long started;

    CocPeerControl(BluetoothAdapter adapter, BluetoothDevice peer, boolean server,
                   int psm, int code, Consumer<String> localEndpoint, Consumer<String> summary) {
        this.adapter = adapter;
        this.peer = peer;
        this.server = server;
        this.inputPsm = psm;
        this.code = code;
        this.localEndpoint = localEndpoint;
        this.summary = summary;
    }
    static boolean eligible(BluetoothDevice device) {
        BluetoothClass kind = device.getBluetoothClass();
        return device.getBondState() == BluetoothDevice.BOND_BONDED
                && kind != null && kind.getMajorDeviceClass() == BluetoothClass.Device.Major.PHONE;
    }
    private synchronized void attach(BluetoothServerSocket value) throws IOException {
        if (closed) { value.close(); throw new IOException("closed"); }
        listener = value;
    }
    private synchronized void attach(BluetoothSocket value) throws IOException {
        if (closed) { value.close(); throw new IOException("closed"); }
        socket = value;
    }
    private synchronized boolean stopped() { return closed; }
    private static void release(Closeable value) {
        if (value != null) try { value.close(); } catch (IOException ignored) {}
    }
    @Override public void close() {
        BluetoothSocket current;
        BluetoothServerSocket bound;
        synchronized (this) {
            closed = true; current = socket; socket = null; bound = listener; listener = null;
        }
        release(current);
        release(bound);
    }
    private synchronized void forget(BluetoothSocket value) {
        if (socket == value) socket = null;
    }
    void run() {
        started = android.os.SystemClock.elapsedRealtime();
        String result = "ERROR";
        try {
            if (stopped()) throw new IOException("closed");
            if (!eligible(peer)) { result = "PEER_NOT_ELIGIBLE"; return; }
            if (!adapter.isEnabled()) { result = "BLUETOOTH_OFF"; return; }
            if (server) runServer();
            else runClient();
            result = "TWO_ROUNDS_VERIFIED";
        } catch (IOException | RuntimeException error) {
            result = stopped() ? "CANCELLED_OR_TIMEOUT" : "ERROR_" + error.getClass().getSimpleName();
        } finally {
            close();
            summary.accept(report(result));
        }
    }
    String report(String result) {
        return "COC_PEER_SUMMARY milestone=ANT-09C; role=" + (server ? "SERVER" : "CLIENT")
                + "; result=" + result + "; stage=" + stage + "; completedRounds=" + rounds
                + "; syntheticBytesEachDirection=" + (rounds * 2 * (16+257+4096))
                + "; elapsedMs=" + (started == 0 ? 0 : android.os.SystemClock.elapsedRealtime()-started)
                + "; appleBootstrap=UNVERIFIED; applePairing=NOT_TESTED; watchReady=false";
    }
    private void runServer() throws IOException {
        stage = "ALLOCATE";
        try (BluetoothServerSocket bound = adapter.listenUsingL2capChannel()) {
            attach(bound);
            int psm = bound.getPsm();
            if (!CocControlFrames.validPsm(psm)) throw new IOException("psm");
            localEndpoint.accept("PSM: " + psm + "   Test code: " + code);
            for (int round = 1; round <= 2; round++) {
                stage = "ACCEPT_" + round;
                try (BluetoothSocket link = bound.accept(60000)) {
                    attach(link);
                    if (!peer.equals(link.getRemoteDevice()) || !eligible(peer))
                        throw new IOException("peer mismatch");
                    exchange(link, round);
                    forget(link);
                }
                rounds = round;
            }
        }
        stage = "CLOSED";
    }
    private void runClient() throws IOException {
        if (!CocControlFrames.validPsm(inputPsm)) throw new IOException("psm");
        for (int round = 1; round <= 2; round++) {
            stage = "CONNECT_" + round;
            if (stopped() || !eligible(peer)) throw new IOException("peer unavailable");
            try (BluetoothSocket link = peer.createL2capChannel(inputPsm)) {
                attach(link);
                link.connect();
                if (!peer.equals(link.getRemoteDevice()) || !eligible(peer)) throw new IOException("peer mismatch");
                exchange(link, round);
                forget(link);
            }
            rounds = round;
        }
        stage = "CLOSED";
    }
    private void exchange(BluetoothSocket link, int round) throws IOException {
        DataInputStream in = new DataInputStream(link.getInputStream());
        DataOutputStream out = new DataOutputStream(link.getOutputStream());
        stage = "TEST_HANDSHAKE_" + round;
        if (server) {
            if (in.readInt() != CocControlFrames.MAGIC || in.readInt() != code || in.readInt() != round)
                throw new IOException("test handshake");
            out.writeInt(CocControlFrames.MAGIC); out.flush();
        } else {
            out.writeInt(CocControlFrames.MAGIC); out.writeInt(code); out.writeInt(round); out.flush();
            if (in.readInt() != CocControlFrames.MAGIC) throw new IOException("test handshake");
        }
        stage = "DATA_" + round;
        for (int size : CocControlFrames.SIZES) {
            if (server) {
                CocControlFrames.echo(in, out, size);
                CocControlFrames.challenge(in, out, size, random);
            } else {
                CocControlFrames.challenge(in, out, size, random);
                CocControlFrames.echo(in, out, size);
            }
        }
        stage = "FINISH_" + round;
        if (server) {
            if (in.readInt() != CocControlFrames.DONE) throw new IOException("finish");
            out.writeInt(CocControlFrames.DONE); out.flush();
        } else {
            out.writeInt(CocControlFrames.DONE); out.flush();
            if (in.readInt() != CocControlFrames.DONE) throw new IOException("finish");
        }
    }
}
