package dev.applewatchandroid.bridge;

import org.junit.Test;
import java.io.*;
import java.util.Arrays;
import static org.junit.Assert.*;

public class CocControlFramesTest {
    @Test public void dynamicPsmRange() {
        assertFalse(CocControlFrames.validPsm(127));
        assertTrue(CocControlFrames.validPsm(128));
        assertTrue(CocControlFrames.validPsm(255));
        assertFalse(CocControlFrames.validPsm(256));
    }
    @Test public void allSizesWithShortReads() throws Exception {
        for (int size : CocControlFrames.SIZES) {
            byte[] expected = new byte[size]; Arrays.fill(expected,(byte) 37);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            CocControlFrames.send(new DataOutputStream(bytes), expected);
            InputStream shortReads = new FilterInputStream(new ByteArrayInputStream(bytes.toByteArray())) {
                @Override public int read(byte[] b,int off,int len) throws IOException {
                    return super.read(b,off,Math.min(3,len));
                }
            };
            assertArrayEquals(expected,CocControlFrames.receive(new DataInputStream(shortReads),size));
        }
    }
    @Test public void rejectsWrongLengthAndTruncation() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        CocControlFrames.send(new DataOutputStream(bytes),new byte[16]);
        try { CocControlFrames.receive(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())),257); fail(); }
        catch (IOException expected) {}
        try { CocControlFrames.receive(new DataInputStream(new ByteArrayInputStream(Arrays.copyOf(bytes.toByteArray(),10))),16); fail(); }
        catch (EOFException expected) {}
    }
    @Test public void rejectsCorruptedEcho() throws Exception {
        try { CocControlFrames.checkEcho(new byte[]{1,2},new byte[]{1,3}); fail(); }
        catch (IOException expected) {}
    }
}
