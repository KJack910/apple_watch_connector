package dev.applewatchandroid.bridge;

import android.content.Context;
import android.net.IpSecAlgorithm;
import android.net.IpSecManager;
import android.net.IpSecTransform;
import java.net.*;
import java.security.SecureRandom;
import java.util.Arrays;

/** Synthetic local socket experiment, not a Watch transport or wire-level audit. */
final class LocalProtectedDatagramControl {
    private static final int TIMEOUT = 1200;
    private static final SecureRandom RANDOM = new SecureRandom();
    private LocalProtectedDatagramControl() {}

    static String run(Context context, IpSecManager manager, boolean ipv6, int aesBits,
                      boolean encapsulated) {
        if (ipv6 && encapsulated) return "NOT_APPLICABLE";
        String phase = "ALLOCATE";
        byte[] key = new byte[aesBits / 8 + 4];
        RANDOM.nextBytes(key);
        try {
            InetAddress local = IpLoopbackControl.address(ipv6);
            if (!local.isLoopbackAddress()) return "REJECTED_NONLOCAL";
            try (IpSecManager.SecurityParameterIndex spi = manager.allocateSecurityParameterIndex(local);
                 IpSecManager.UdpEncapsulationSocket encap = encapsulated
                         ? manager.openUdpEncapsulationSocket() : null) {
                phase = "BUILD";
                IpSecTransform.Builder builder = new IpSecTransform.Builder(context)
                        .setAuthenticatedEncryption(new IpSecAlgorithm(
                                IpSecAlgorithm.AUTH_CRYPT_AES_GCM, key, 128));
                if (encap != null) builder.setIpv4Encapsulation(encap, encap.getPort());
                try (IpSecTransform transform = builder.buildTransportModeTransform(local, spi);
                     DatagramSocket tx = new DatagramSocket(new InetSocketAddress(local, 0));
                     DatagramSocket rx = new DatagramSocket(new InetSocketAddress(local, 0))) {
                    tx.connect(local, rx.getLocalPort());
                    rx.connect(local, tx.getLocalPort());
                    rx.setSoTimeout(TIMEOUT);
                    phase = "ATTACH_IN";
                    manager.applyTransportModeTransform(rx, IpSecManager.DIRECTION_IN, transform);
                    phase = "PLAINTEXT_CONTROL";
                    byte[] plain = new byte[32];
                    RANDOM.nextBytes(plain);
                    tx.send(new DatagramPacket(plain, plain.length));
                    String negative;
                    try { negative = receive(rx, plain) ? "DELIVERED" : "OTHER_DATA"; }
                    catch (SocketTimeoutException expected) { negative = "NOT_OBSERVED"; }
                    phase = "ATTACH_OUT";
                    manager.applyTransportModeTransform(tx, IpSecManager.DIRECTION_OUT, transform);
                    phase = "PROTECTED_DELIVERY";
                    byte[] fixture = new byte[32];
                    RANDOM.nextBytes(fixture);
                    tx.send(new DatagramPacket(fixture, fixture.length));
                    String positive;
                    try { positive = receive(rx, fixture) ? "MATCH" : "MISMATCH"; }
                    catch (SocketTimeoutException expected) { positive = "TIMEOUT"; }
                    return "plaintext=" + negative + "; protected=" + positive
                            + "; wireEncryption=UNVERIFIED";
                }
            }
        } catch (SecurityException error) {
            return "phase=" + phase + "; result=PERMISSION_DENIED";
        } catch (Exception | LinkageError error) {
            return "phase=" + phase + "; result=ERROR:" + error.getClass().getSimpleName();
        } finally { Arrays.fill(key, (byte) 0); }
    }

    private static boolean receive(DatagramSocket socket, byte[] fixture) throws Exception {
        DatagramPacket packet = new DatagramPacket(new byte[128], 128);
        socket.receive(packet);
        return packet.getAddress().isLoopbackAddress() && packet.getLength() == fixture.length
                && Arrays.equals(fixture, Arrays.copyOfRange(packet.getData(), packet.getOffset(),
                        packet.getOffset() + packet.getLength()));
    }
}
