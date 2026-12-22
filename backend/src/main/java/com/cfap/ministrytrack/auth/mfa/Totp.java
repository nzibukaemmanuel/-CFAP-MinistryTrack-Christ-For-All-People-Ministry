package com.cfap.ministrytrack.auth.mfa;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Time-based one-time passwords (RFC 6238): 6 digits, 30-second steps, HMAC-SHA1, as every authenticator app expects. */
public final class Totp {
    static final int STEP_SECONDS = 30;
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom RANDOM = new SecureRandom();

    private Totp() { }

    /** A new random 160-bit secret in Base32, the form authenticator apps take. */
    public static String newSecret() {
        byte[] b = new byte[20];
        RANDOM.nextBytes(b);
        return base32(b);
    }

    public static String code(String secret, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(unbase32(secret), "HmacSHA1"));
            byte[] h = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int o = h[h.length - 1] & 0x0f;
            int bin = ((h[o] & 0x7f) << 24) | ((h[o + 1] & 0xff) << 16) | ((h[o + 2] & 0xff) << 8) | (h[o + 3] & 0xff);
            return String.format("%06d", bin % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static long stepAt(Instant t) { return Math.floorDiv(t.getEpochSecond(), STEP_SECONDS); }

    /** The time-step the code belongs to, allowing one step either side for clock drift, or -1 when it matches none. */
    public static long matchStep(String secret, String candidate, Instant now) {
        long current = stepAt(now);
        long found = -1;
        for (long s = current - 1; s <= current + 1; s++) {
            // compare every window in constant time so timing does not reveal which one was close
            if (MessageDigest.isEqual(code(secret, s).getBytes(), candidate.getBytes())) found = s;
        }
        return found;
    }

    static String base32(byte[] data) {
        StringBuilder out = new StringBuilder();
        int buffer = 0, bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) { out.append(ALPHABET.charAt((buffer >> (bits - 5)) & 31)); bits -= 5; }
        }
        if (bits > 0) out.append(ALPHABET.charAt((buffer << (5 - bits)) & 31));
        return out.toString();
    }

    static byte[] unbase32(String s) {
        String in = s.replace("=", "").replace(" ", "").toUpperCase();
        byte[] out = new byte[in.length() * 5 / 8];
        int buffer = 0, bits = 0, n = 0;
        for (char c : in.toCharArray()) {
            int v = ALPHABET.indexOf(c);
            if (v < 0) throw new IllegalArgumentException("Not a Base32 secret");
            buffer = (buffer << 5) | v;
            bits += 5;
            if (bits >= 8) { out[n++] = (byte) ((buffer >> (bits - 8)) & 0xff); bits -= 8; }
        }
        return out;
    }
}
