package com.cfap.ministrytrack.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.cfap.ministrytrack.auth.mfa.MfaCrypto;
import com.cfap.ministrytrack.auth.mfa.Totp;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TotpTest {
    private static AuthProperties props(String secret) { return new AuthProperties(secret, null, null, false, 0, null, null, null, false, false, null, null, null); }

    // RFC 6238 test secret "12345678901234567890" in Base32
    private static final String RFC_SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    @Test
    void matchesTheRfc6238TestVectors() {
        // the RFC lists 8-digit codes; the 6-digit code is their last six digits
        assertThat(Totp.code(RFC_SECRET, 59 / 30)).isEqualTo("287082");
        assertThat(Totp.code(RFC_SECRET, 1111111109L / 30)).isEqualTo("081804");
        assertThat(Totp.code(RFC_SECRET, 2000000000L / 30)).isEqualTo("279037");
    }

    @Test
    void acceptsOneStepOfClockDriftButNothingFurther() {
        Instant now = Instant.ofEpochSecond(1_111_111_109L);
        long step = Totp.stepAt(now);
        assertThat(Totp.matchStep(RFC_SECRET, Totp.code(RFC_SECRET, step), now)).isEqualTo(step);
        assertThat(Totp.matchStep(RFC_SECRET, Totp.code(RFC_SECRET, step - 1), now)).isEqualTo(step - 1);
        assertThat(Totp.matchStep(RFC_SECRET, Totp.code(RFC_SECRET, step + 1), now)).isEqualTo(step + 1);
        assertThat(Totp.matchStep(RFC_SECRET, Totp.code(RFC_SECRET, step + 2), now)).isEqualTo(-1);
        assertThat(Totp.matchStep(RFC_SECRET, "000000".equals(Totp.code(RFC_SECRET, step)) ? "111111" : "000000", now)).isEqualTo(-1);
    }

    @Test
    void newSecretsAreRandomBase32AndSecretsAreEncryptedAtRest() throws Exception {
        String a = Totp.newSecret(), b = Totp.newSecret();
        assertThat(a).hasSize(32).matches("[A-Z2-7]+").isNotEqualTo(b);
        MfaCrypto crypto = new MfaCrypto(props("a-test-secret-that-is-long-enough-123456"));
        String stored = crypto.encrypt(a);
        assertThat(stored).doesNotContain(a);
        assertThat(crypto.decrypt(stored)).isEqualTo(a);
        assertThat(crypto.encrypt(a)).isNotEqualTo(stored); // a fresh nonce each time
        MfaCrypto other = new MfaCrypto(props("another-secret-that-is-long-enough-123456"));
        org.junit.jupiter.api.Assertions.assertThrows(java.security.GeneralSecurityException.class, () -> other.decrypt(stored));
    }
}
