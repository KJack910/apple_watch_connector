package dev.applewatchandroid.bridge;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.*;
import java.util.Arrays;

/** Bounded local-only control. No remote endpoint or Watch traffic. */
final class IpLoopbackControl {
    private static final int TIMEOUT_MS = 1500;
    private static final byte[] FIXTURE = {65, 78, 84, 49, 49, 66};

    static boolean tcp(boolean ipv6) throws IOException {
        InetAddress local = address(ipv6);
        try (ServerSocket listener = new ServerSocket();
             Socket client = new Socket()) {
            listener.bind(new InetSocketAddress(local, 0), 1);
            listener.setSoTimeout(TIMEOUT_MS);
            client.connect(new InetSocketAddress(local, listener.getLocalPort()), TIMEOUT_MS);
            client.setSoTimeout(TIMEOUT_MS);
            try (Socket accepted = listener.accept()) {
                accepted.setSoTimeout(TIMEOUT_MS);
                if (!accepted.getInetAddress().isLoopbackAddress()) return false;
                DataOutputStream request = new DataOutputStream(client.getOutputStream());
                request.write(FIXTURE);
                request.flush();
                byte[] observed = new byte[FIXTURE.length];
                new DataInputStream(accepted.getInputStream()).readFully(observed);
                if (!Arrays.equals(FIXTURE, observed)) return false;
                DataOutputStream reply = new DataOutputStream(accepted.getOutputStream());
                reply.write(observed);
                reply.flush();
                byte[] echoed = new byte[FIXTURE.length];
                new DataInputStream(client.getInputStream()).readFully(echoed);
                return Arrays.equals(FIXTURE, echoed);
            }
        }
    }

    static boolean udp(boolean ipv6) throws IOException {
        InetAddress local = address(ipv6);
        try (DatagramSocket receiver = new DatagramSocket(new InetSocketAddress(local, 0));
             DatagramSocket sender = new DatagramSocket(new InetSocketAddress(local, 0))) {
            receiver.connect(local, sender.getLocalPort());
            sender.connect(local, receiver.getLocalPort());
            receiver.setSoTimeout(TIMEOUT_MS);
            sender.setSoTimeout(TIMEOUT_MS);
            sender.send(new DatagramPacket(FIXTURE, FIXTURE.length, local, receiver.getLocalPort()));
            DatagramPacket observed = new DatagramPacket(new byte[64], 64);
            receiver.receive(observed);
            if (!matches(observed)) return false;
            receiver.send(new DatagramPacket(observed.getData(), observed.getLength(), local, sender.getLocalPort()));
            DatagramPacket echoed = new DatagramPacket(new byte[64], 64);
            sender.receive(echoed);
            return matches(echoed);
        }
    }

    private static boolean matches(DatagramPacket packet) {
        return packet.getAddress().isLoopbackAddress() && packet.getLength() == FIXTURE.length
                && Arrays.equals(FIXTURE, Arrays.copyOfRange(packet.getData(), packet.getOffset(),
                        packet.getOffset() + packet.getLength()));
    }

    static InetAddress address(boolean ipv6) throws UnknownHostException {
        byte[] bytes = ipv6 ? new byte[16] : new byte[]{127, 0, 0, 1};
        if (ipv6) bytes[15] = 1;
        return InetAddress.getByAddress(bytes);
    }
}
