package dev.applewatchandroid.bridge;

import android.content.Context;
import android.net.IpSecAlgorithm;
import android.net.IpSecManager;
import android.net.IpSecTransform;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.util.Arrays;

/** Tests only local transform creation and attachment, not encrypted traffic or peer authentication. */
final class LocalIpSecTransformControl {
    private LocalIpSecTransformControl() {}

    static boolean run(Context context, IpSecManager manager, boolean ipv6) throws Exception {
        InetAddress local = IpLoopbackControl.address(ipv6);
        if (!local.isLoopbackAddress()) throw new IllegalStateException("loopback required");
        byte[] keyMaterial = new byte[20]; // RFC 4106: 128-bit AES key plus 32-bit salt
        new SecureRandom().nextBytes(keyMaterial);
        try (IpSecManager.SecurityParameterIndex spi = manager.allocateSecurityParameterIndex(local);
             IpSecTransform transform = new IpSecTransform.Builder(context)
                     .setAuthenticatedEncryption(new IpSecAlgorithm(
                             IpSecAlgorithm.AUTH_CRYPT_AES_GCM, keyMaterial, 128))
                     .buildTransportModeTransform(local, spi)) {
            try (DatagramSocket socket = new DatagramSocket(new InetSocketAddress(local, 0))) {
                manager.applyTransportModeTransform(socket, IpSecManager.DIRECTION_OUT, transform);
                // No packets sent. Socket closes before transform. Success means attach returned.
                return true;
            }
        } finally {
            Arrays.fill(keyMaterial, (byte) 0);
        }
    }
}
