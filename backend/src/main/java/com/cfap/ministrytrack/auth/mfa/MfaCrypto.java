package com.cfap.ministrytrack.auth.mfa;

import com.cfap.ministrytrack.auth.AuthProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Encrypts authenticator secrets at rest (AES-256-GCM). The key is derived from JWT_SECRET, so no extra secret has to be managed.
 * Changing JWT_SECRET makes stored secrets unreadable; an administrator then resets two-step sign-in for the affected people.
 * Without a configured secret (development only) a random key lives until the server restarts.
 */
@Component
public class MfaCrypto {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SecretKey key;

    public MfaCrypto(AuthProperties props) {
        byte[] base = props.jwtSecret() == null || props.jwtSecret().isBlank() ? randomBytes(48) : props.jwtSecret().getBytes(StandardCharsets.UTF_8);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(base, "HmacSHA256"));
            this.key = new SecretKeySpec(mac.doFinal("cfap-mfa-secret-v1".getBytes(StandardCharsets.UTF_8)), "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] randomBytes(int n) { byte[] b = new byte[n]; RANDOM.nextBytes(b); return b; }

    public String encrypt(String plain) {
        try {
            byte[] iv = randomBytes(12);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] all = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(ct, 0, all, iv.length, ct.length);
            return Base64.getEncoder().encodeToString(all);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** @throws GeneralSecurityException when the value was written with another key or has been altered */
    public String decrypt(String stored) throws GeneralSecurityException {
        byte[] all = Base64.getDecoder().decode(stored);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, all, 0, 12));
        return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
    }
}
