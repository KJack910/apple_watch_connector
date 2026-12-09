package dev.applewatchandroid.bridge;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import java.io.IOException;
import java.net.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Receive-only, user-selected local IPv4 peer. No responses or pairing changes. */
final class WatchIpIngressProbe implements AutoCloseable {
    private final Context context;
    private final Inet4Address peer;
    private final Consumer<String> report;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final List<DatagramSocket> active = new ArrayList<>();
    private boolean started;
    private static final int WINDOW_MS = 45000;

    WatchIpIngressProbe(Context context, String input, Consumer<String> report) throws UnknownHostException {
        this.context = context.getApplicationContext();
        this.peer = parse(input);
        this.report = report;
    }

    static Inet4Address parse(String input) throws UnknownHostException {
        String[] parts = input.trim().split("\\.", -1);
        if (parts.length != 4) throw new IllegalArgumentException("IPv4 required");
        byte[] bytes = new byte[4];
        for (int i = 0; i < 4; i++) {
            if (!parts[i].matches("[0-9]{1,3}")) throw new IllegalArgumentException("Invalid address");
            int n = Integer.parseInt(parts[i]);
            if (n > 255) throw new IllegalArgumentException("Invalid address");
            bytes[i] = (byte)n;
        }
        Inet4Address address = (Inet4Address)InetAddress.getByAddress(bytes);
        if (!address.isSiteLocalAddress()) throw new IllegalArgumentException("Private LAN IPv4 required");
        return address;
    }

    static boolean sameSubnet(InetAddress a, InetAddress b, int prefix) {
        byte[] x = a.getAddress(), y = b.getAddress();
        if (x.length != 4 || y.length != 4 || prefix < 1 || prefix > 32) return false;
        for (int i = 0; i < prefix; i++) {
            int mask = 1 << (7 - i % 8);
            if ((x[i / 8] & mask) != (y[i / 8] & mask)) return false;
        }
        return true;
    }

    synchronized void start() {
        if (started || cancelled.get()) return;
        started = true;
        new Thread(this::run, "watch-ip-ingress").start();
    }

    @SuppressWarnings("deprecation") // one-shot inventory
    private void run() {
        List<Lane> lanes = new ArrayList<>();
        String outcome = "NO_OBSERVATION";
        try {
            if (cancelled.get()) return;
            ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
            if (cm == null) { outcome = "NETWORK_UNAVAILABLE"; return; }
            Network selected = null;
            InetAddress local = null;
            int matches = 0;
            for (Network network : cm.getAllNetworks()) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
                LinkProperties props = cm.getLinkProperties(network);
                if (props == null) continue;
                for (LinkAddress link : props.getLinkAddresses()) {
                    InetAddress candidate = link.getAddress();
                    if (candidate.equals(peer) || !sameSubnet(candidate, peer, link.getPrefixLength())) continue;
                    selected = network;
                    local = candidate;
                    matches++;
                }
            }
            if (matches != 1) { outcome = matches == 0 ? "NO_MATCHING_WIFI_SUBNET" : "AMBIGUOUS_WIFI_SUBNET"; return; }
            for (int port : new int[]{500, 4500}) {
                if (cancelled.get()) break;
                DatagramSocket socket = null;
                try {
                    socket = new DatagramSocket(null);
                    selected.bindSocket(socket);
                    socket.bind(new InetSocketAddress(local, port));
                    socket.setSoTimeout(200);
                    synchronized (this) {
                        if (cancelled.get()) { socket.close(); break; }
                        active.add(socket);
                    }
                    lanes.add(new Lane(port, socket));
                    report.accept("WATCH_INGRESS_BIND port=" + port + "; result=PASS");
                    socket = null;
                } catch (Exception error) {
                    report.accept("WATCH_INGRESS_BIND port=" + port + "; result=ERROR:" + error.getClass().getSimpleName());
                } finally {
                    if (socket != null) socket.close();
                }
            }
            if (lanes.isEmpty()) { outcome = "NO_LISTENER_AVAILABLE"; return; }
            report.accept("WATCH_INGRESS_LISTEN windowSeconds=45; peerFilter=OWNER_SELECTED; responses=false");
            long deadline = SystemClock.elapsedRealtime() + WINDOW_MS;
            byte[] buffer = new byte[2048];
            while (!cancelled.get() && SystemClock.elapsedRealtime() < deadline) {
                for (Lane lane : lanes) {
                    if (cancelled.get() || SystemClock.elapsedRealtime() >= deadline) break;
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    try {
                        lane.socket.receive(packet);
                        if (!peer.equals(packet.getAddress())) continue;
                        lane.total++;
                        String kind = classify(lane.port, buffer, packet.getLength());
                        if ("IKEV2_SHAPED".equals(kind)) lane.ike++;
                        else if ("ESP_SHAPED".equals(kind)) lane.esp++;
                        else lane.other++;
                    } catch (SocketTimeoutException ignored) {
                        // Bounded polling only; no traffic transmitted.
                    } catch (IOException error) {
                        if (!cancelled.get()) report.accept("WATCH_INGRESS_RECEIVE_ERROR port=" + lane.port
                                + "; type=" + error.getClass().getSimpleName());
                        outcome = "RECEIVE_ERROR";
                        return;
                    }
                }
            }
            outcome = cancelled.get() ? "CANCELLED" : lanes.stream().anyMatch(l -> l.total > 0)
                    ? "SELECTED_IP_DATAGRAM_OBSERVED" : "NO_SELECTED_IP_DATAGRAM";
        } catch (RuntimeException error) {
            outcome = "ERROR:" + error.getClass().getSimpleName();
        } finally {
            close();
            for (Lane lane : lanes) report.accept("WATCH_INGRESS_COUNT port=" + lane.port
                    + "; selectedIpPackets=" + lane.total + "; ikev2Shaped=" + lane.ike
                    + "; espShaped=" + lane.esp + "; other=" + lane.other);
            report.accept("WATCH_INGRESS_SUMMARY result=" + outcome
                    + "; sourceIdentity=UNVERIFIED; endpoint=UNVERIFIED; authenticatedSession=UNVERIFIED; watchReady=false; responses=false");
        }
    }

    static String classify(int port, byte[] bytes, int length) {
        if (length < 0 || length > bytes.length) return "OTHER";
        int offset = 0;
        if (port == 4500) {
            if (length < 4) return "OTHER";
            boolean marker = bytes[0] == 0 && bytes[1] == 0 && bytes[2] == 0 && bytes[3] == 0;
            if (!marker) return length >= 8 ? "ESP_SHAPED" : "OTHER";
            offset = 4;
        } else if (port != 500) return "OTHER";
        if (length - offset < 28 || (bytes[offset + 17] & 0xf0) != 0x20) return "OTHER";
        long declared = 0;
        for (int i = 24; i < 28; i++) declared = (declared << 8) | (bytes[offset + i] & 255);
        return declared == length - offset ? "IKEV2_SHAPED" : "OTHER";
    }

    @Override public synchronized void close() {
        cancelled.set(true);
        for (DatagramSocket socket : active) socket.close();
        active.clear();
    }

    private static final class Lane {
        final int port;
        final DatagramSocket socket;
        long total, ike, esp, other;
        Lane(int port, DatagramSocket socket) { this.port = port; this.socket = socket; }
    }
}
