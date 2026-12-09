package dev.applewatchandroid.bridge;

import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.IpSecManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.net.Inet4Address;
import java.net.Inet6Address;

/** Public-SDK prerequisites only: never searches for or contacts a Watch endpoint. */
final class StockIpCapabilityProbe {
    private StockIpCapabilityProbe() {}

    interface Check { boolean run() throws Exception; }

    static String run(Context context) {
        StringBuilder report = new StringBuilder("IP_CONTROL_BEGIN milestone=ANT-12; SDK=")
                .append(android.os.Build.VERSION.SDK_INT).append('\n');
        report.append(snapshot(context)).append('\n');
        append(report, "TCP_LOOPBACK_V4", () -> IpLoopbackControl.tcp(false));
        append(report, "UDP_LOOPBACK_V4", () -> IpLoopbackControl.udp(false));
        append(report, "TCP_LOOPBACK_V6", () -> IpLoopbackControl.tcp(true));
        append(report, "UDP_LOOPBACK_V6", () -> IpLoopbackControl.udp(true));
        IpSecManager manager = context.getSystemService(IpSecManager.class);
        if (manager == null) {
            report.append("IPSEC_SPI_V4=UNAVAILABLE\nIPSEC_SPI_V6=UNAVAILABLE\n")
                    .append("IPSEC_UDP_ENCAP=UNAVAILABLE\nIPSEC_ATTACH_V4=UNAVAILABLE\nIPSEC_ATTACH_V6=UNAVAILABLE\n");
        } else {
            append(report, "IPSEC_ATTACH_V4", () -> LocalIpSecTransformControl.run(context, manager, false));
            append(report, "IPSEC_ATTACH_V6", () -> LocalIpSecTransformControl.run(context, manager, true));
            append(report, "IPSEC_SPI_V4", () -> allocate(manager, false));
            append(report, "IPSEC_SPI_V6", () -> allocate(manager, true));
            append(report, "IPSEC_UDP_ENCAP", () -> {
                try (IpSecManager.UdpEncapsulationSocket socket = manager.openUdpEncapsulationSocket()) {
                    return socket.getPort() > 0;
                }
            });
        }
        if (manager != null) {
            for (boolean ipv6 : new boolean[]{false, true}) {
                for (int bits : new int[]{128, 256}) {
                    report.append("IPSEC_GCM").append(bits).append(ipv6 ? "_V6=" : "_V4=")
                            .append(LocalProtectedDatagramControl.run(context, manager, ipv6, bits, false)).append('\n');
                }
            }
            report.append("IPSEC_GCM128_V4_ENCAP=")
                    .append(LocalProtectedDatagramControl.run(context, manager, false, 128, true)).append('\n');
        } else {
            report.append("PROTECTED_DATAGRAM_MATRIX=UNAVAILABLE\n");
        }
        report.append("IPSEC_TUNNEL_FEATURE=")
                .append(context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_IPSEC_TUNNELS))
                .append('\n');
        return report.append("IP_CONTROL_SUMMARY endpoint=UNVERIFIED; authenticatedSession=UNVERIFIED; ")
                .append("transport=LOCAL_CONTROL_ONLY; watchReady=false; pairing=NOT_IMPLEMENTED; ")
                .append("applicationPayloadWrites=false").toString();
    }

    private static boolean allocate(IpSecManager manager, boolean ipv6) throws Exception {
        try (IpSecManager.SecurityParameterIndex spi =
                     manager.allocateSecurityParameterIndex(IpLoopbackControl.address(ipv6))) {
            return spi.getSpi() != 0;
        }
    }

    private static void append(StringBuilder report, String label, Check check) {
        report.append(label).append('=');
        try {
            report.append(check.run() ? "PASS" : "FAIL");
        } catch (SecurityException error) {
            report.append("PERMISSION_DENIED");
        } catch (Exception | LinkageError error) {
            report.append("ERROR:").append(error.getClass().getSimpleName());
        }
        report.append('\n');
    }

    @SuppressWarnings("deprecation") // intentionally a one-shot diagnostic, not persistent monitoring
    private static String snapshot(Context context) {
        try {
            ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
            if (cm == null) return "NETWORK_SNAPSHOT=UNAVAILABLE";
            boolean wifi = false, v4 = false, v6 = false, vpn = false;
            for (Network network : cm.getAllNetworks()) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (caps == null) continue;
                vpn |= caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
                wifi = true;
                LinkProperties properties = cm.getLinkProperties(network);
                if (properties == null) continue;
                for (LinkAddress link : properties.getLinkAddresses()) {
                    v4 |= link.getAddress() instanceof Inet4Address;
                    v6 |= link.getAddress() instanceof Inet6Address;
                }
            }
            return "NETWORK_SNAPSHOT wifiVisible=" + wifi + "; wifiIPv4Present=" + v4
                    + "; wifiIPv6Present=" + v6 + "; vpnVisible=" + vpn + "; instantaneous=true";
        } catch (SecurityException error) {
            return "NETWORK_SNAPSHOT=PERMISSION_DENIED";
        } catch (RuntimeException error) {
            return "NETWORK_SNAPSHOT=ERROR:" + error.getClass().getSimpleName();
        }
    }
}
