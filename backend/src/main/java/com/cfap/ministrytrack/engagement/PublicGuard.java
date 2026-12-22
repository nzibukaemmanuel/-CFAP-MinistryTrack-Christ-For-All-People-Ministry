package com.cfap.ministrytrack.engagement;

import com.cfap.ministrytrack.auth.AuthProperties;
import com.cfap.ministrytrack.common.exception.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Keeps bots out of the public forms without a third-party service: a small signed sum that must be answered, a hidden field
 * that people leave empty, and a per-address limit on submissions. The answer is never sent to the browser; the token only
 * carries an expiry and a random value, and the server recomputes the signature from the answer it receives. Each token works once.
 * In-memory and single-instance by design, like the sign-in limiter.
 */
@Component
public class PublicGuard {
    public record Challenge(String question, String token) { }

    static final Duration LIFETIME = Duration.ofMinutes(15);
    static final int PER_ADDRESS = 6;
    static final Duration WINDOW = Duration.ofMinutes(10);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final byte[] key;
    private final Map<String, Long> used = new ConcurrentHashMap<>();
    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    public PublicGuard(AuthProperties props) {
        byte[] base = props.jwtSecret() == null || props.jwtSecret().isBlank() ? randomBytes(48) : props.jwtSecret().getBytes(StandardCharsets.UTF_8);
        this.key = hmac(base, "cfap-public-form-v1".getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] randomBytes(int n) { byte[] b = new byte[n]; RANDOM.nextBytes(b); return b; }

    private static byte[] hmac(byte[] k, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(k, "HmacSHA256"));
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    private String sign(long exp, String nonce, int answer) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hmac(key, (exp + "|" + nonce + "|" + answer).getBytes(StandardCharsets.UTF_8)));
    }

    public Challenge issue() {
        int a = 2 + RANDOM.nextInt(8), b = 2 + RANDOM.nextInt(8);
        long exp = System.currentTimeMillis() + LIFETIME.toMillis();
        String nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(9));
        return new Challenge("What is " + a + " + " + b + "?", exp + "." + nonce + "." + sign(exp, nonce, a + b));
    }

    /** Throws 400 unless the token is genuine, unexpired, unused and the answer is right. */
    public void check(String token, String answer, String honeypot) {
        if (honeypot != null && !honeypot.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, "CHALLENGE_FAILED", "Please try again");
        ApiException bad = new ApiException(HttpStatus.BAD_REQUEST, "CHALLENGE_FAILED", "The answer to the sum was not right. Please try again.");
        if (token == null || answer == null) throw bad;
        String[] p = token.split("\\.");
        if (p.length != 3) throw bad;
        long exp;
        int given;
        try { exp = Long.parseLong(p[0]); given = Integer.parseInt(answer.trim()); } catch (NumberFormatException e) { throw bad; }
        if (exp < System.currentTimeMillis()) throw new ApiException(HttpStatus.BAD_REQUEST, "CHALLENGE_EXPIRED", "The page was open for too long. Please try again.");
        if (!MessageDigest.isEqual(sign(exp, p[1], given).getBytes(StandardCharsets.UTF_8), p[2].getBytes(StandardCharsets.UTF_8))) throw bad;
        if (used.putIfAbsent(p[1], exp) != null) throw bad; // each sum can be used once
        if (used.size() > 5_000) { long now = System.currentTimeMillis(); used.values().removeIf(e -> e < now); }
    }

    /** At most a few submissions of one form from one address in ten minutes. */
    public void limit(String ip, String form) {
        long now = System.currentTimeMillis();
        Deque<Long> q = hits.computeIfAbsent(form + ":" + ip, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > WINDOW.toMillis()) q.pollFirst();
            if (q.size() >= PER_ADDRESS) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many submissions. Please wait a few minutes and try again.");
            q.addLast(now);
        }
        if (hits.size() > 10_000) hits.entrySet().removeIf(e -> { synchronized (e.getValue()) { return e.getValue().isEmpty() || now - e.getValue().peekLast() > WINDOW.toMillis(); } });
    }

    public void reset() { hits.clear(); used.clear(); }
}
