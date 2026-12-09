package dev.applewatchandroid.bridge;

import org.junit.Test;
import org.junit.Assume;
import java.net.ServerSocket;
import java.net.InetSocketAddress;
import java.io.IOException;
import static org.junit.Assert.*;

public class IpLoopbackControlTest {
    @Test public void ipv4TcpRoundtrip() throws Exception { assertTrue(IpLoopbackControl.tcp(false)); }
    @Test public void ipv4UdpRoundtrip() throws Exception { assertTrue(IpLoopbackControl.udp(false)); }
    @Test public void ipv6TcpRoundtrip() throws Exception {
        requireIpv6();
        assertTrue(IpLoopbackControl.tcp(true));
    }
    @Test public void ipv6UdpRoundtrip() throws Exception {
        requireIpv6();
        assertTrue(IpLoopbackControl.udp(true));
    }
    @Test public void addressesAreLoopbackOnly() throws Exception {
        assertTrue(IpLoopbackControl.address(false).isLoopbackAddress());
        assertTrue(IpLoopbackControl.address(true).isLoopbackAddress());
        assertEquals(4, IpLoopbackControl.address(false).getAddress().length);
        assertEquals(16, IpLoopbackControl.address(true).getAddress().length);
    }
    private static void requireIpv6() throws Exception {
        try (ServerSocket socket = new ServerSocket()) {
            socket.bind(new InetSocketAddress(IpLoopbackControl.address(true), 0));
        } catch (IOException error) {
            Assume.assumeNoException("Host has no IPv6 loopback", error);
        }
    }
}
