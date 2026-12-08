package dev.applewatchandroid.bridge;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Arrays;

/** Private synthetic test protocol, not an Apple protocol. */
final class CocControlFrames {
    static final int MAGIC = 0x434f4331;
    static final int DONE = 0x444f4e45;
    static final int[] SIZES = {16, 257, 4096};
    static boolean validPsm(int value) { return value >= 128 && value <= 255; }

    static void send(DataOutputStream out, byte[] bytes) throws IOException {
        if (bytes.length < 1 || bytes.length > 4096) throw new IOException("size");
        out.writeInt(bytes.length);
        for (int i = 0; i < bytes.length; i += 37) {
            out.write(bytes, i, Math.min(37, bytes.length-i));
        }
        out.flush();
    }
    static byte[] receive(DataInputStream in, int expected) throws IOException {
        if (expected < 1 || expected > 4096 || in.readInt() != expected) throw new IOException("length");
        byte[] bytes = new byte[expected];
        in.readFully(bytes);
        return bytes;
    }
    static void checkEcho(byte[] expected, byte[] actual) throws IOException {
        if (!Arrays.equals(expected, actual)) throw new IOException("integrity");
    }
    static void challenge(DataInputStream in, DataOutputStream out, int size, SecureRandom random) throws IOException {
        byte[] bytes = new byte[size];
        random.nextBytes(bytes);
        send(out, bytes);
        checkEcho(bytes, receive(in, size));
    }
    static void echo(DataInputStream in, DataOutputStream out, int size) throws IOException {
        send(out, receive(in, size));
    }
    private CocControlFrames() {}
}
