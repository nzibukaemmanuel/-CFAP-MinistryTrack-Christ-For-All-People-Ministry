package com.cfap.ministrytrack.auth;

import com.cfap.ministrytrack.common.exception.ApiException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * In-memory sliding-window limiter for credential endpoints (per client IP, and per IP+account).
 * Single-instance by design; move to a shared store (e.g. Redis) if the API is scaled horizontally.
 * Per-account lockout in the database is the cross-instance defence.
 */
@Component
public class LoginRateLimiter {
    static final int PER_IP = 30;
    static final int PER_IP_ACCOUNT = 10;
    static final Duration WINDOW = Duration.ofMinutes(1);

    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    public void check(String ip, String account) {
        take("ip:" + ip, PER_IP);
        take("ipacct:" + ip + ":" + account, PER_IP_ACCOUNT);
        if (hits.size() > 10_000) prune();
    }

    private void take(String key, int limit) {
        long now = System.currentTimeMillis();
        Deque<Long> q = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > WINDOW.toMillis()) q.pollFirst();
            if (q.size() >= limit) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many attempts. Please wait a minute and try again.");
            }
            q.addLast(now);
        }
    }

    private void prune() {
        long now = System.currentTimeMillis();
        hits.entrySet().removeIf(e -> { synchronized (e.getValue()) {
            return e.getValue().isEmpty() || now - e.getValue().peekLast() > WINDOW.toMillis(); } });
    }

    public void reset() { hits.clear(); }
}
