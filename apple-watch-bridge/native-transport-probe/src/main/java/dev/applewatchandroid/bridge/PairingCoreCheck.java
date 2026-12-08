package dev.applewatchandroid.bridge;

import java.security.SecureRandom;
import java.util.Arrays;
import org.bouncycastle.math.ec.rfc7748.X448;

/** Offline shared codec and X448 checks. Synthetic local keys only; no radio. */
final class PairingCoreCheck {
    record Result(boolean controlFrame, boolean pairingFrame, boolean x448) {
        boolean passed() { return controlFrame && pairingFrame && x448; }
        String report() {
            return "LOCAL_CORE_CHECK; controlFrame=" + controlFrame + "; pairingFrame=" + pairingFrame
                    + "; x448Agreement=" + x448 + "; result=" + (passed() ? "PASS" : "FAIL")
                    + "; scope=OFFLINE_LOCAL_ONLY; appleAuthentication=NOT_TESTED; watchReady=false";
        }
    }
    static Result run() {
        SecureRandom random = new SecureRandom();
        IkeV2Codec.InitiatorState control = null, pairing = null;
        byte[] left = new byte[56], right = new byte[56];
        try {
            control = IkeV2Codec.createControlSaInit(random);
            pairing = IkeV2Codec.createPairingSaInit(random);
            boolean c = roundtrip(control, IkeV2Codec.CONTROL_SA_INIT_LENGTH);
            boolean p = roundtrip(pairing, IkeV2Codec.PAIRING_SA_INIT_LENGTH);
            boolean x = X448.calculateAgreement(control.x448PrivateKey, 0, pairing.x448PublicKey, 0, left, 0)
                    && X448.calculateAgreement(pairing.x448PrivateKey, 0, control.x448PublicKey, 0, right, 0)
                    && java.security.MessageDigest.isEqual(left, right);
            return new Result(c,p,x);
        } finally {
            if (control != null) Arrays.fill(control.x448PrivateKey, (byte)0);
            if (pairing != null) Arrays.fill(pairing.x448PrivateKey, (byte)0);
            Arrays.fill(left, (byte)0); Arrays.fill(right, (byte)0);
        }
    }
    private static boolean roundtrip(IkeV2Codec.InitiatorState state, int expectedLength) {
        if (state.ikePacket.length != expectedLength) return false;
        byte[] frame = IkeV2Codec.encodeUikeFrame(state.ikePacket);
        IkeV2Codec.UikeStreamDecoder decoder = new IkeV2Codec.UikeStreamDecoder();
        if (!decoder.push(Arrays.copyOfRange(frame,0,2)).isEmpty()) return false;
        var messages = decoder.push(Arrays.copyOfRange(frame,2,frame.length));
        return messages.size() == 1 && Arrays.equals(state.ikePacket,messages.get(0))
                && decoder.bufferedLength() == 0;
    }
    private PairingCoreCheck() {}
}
