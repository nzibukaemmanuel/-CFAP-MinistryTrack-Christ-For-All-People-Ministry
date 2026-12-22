package com.cfap.ministrytrack.notifications;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Pushes a notification to a signed-in user's open browser tabs the moment it is committed (server-sent events).
 * Only a short payload is sent; the full notification is still read through the normal, permission-checked API.
 * Connections are in memory, so with several backend instances a shared broker would be needed; a missed push is harmless
 * because the page also refreshes the unread count periodically.
 */
@Component
public class LiveNotifications {
    public record Push(String type, String title, String message, String entityType, UUID entityId) { }

    private static final int MAX_PER_USER = 5;
    private final Map<UUID, Set<SseEmitter>> byUser = new ConcurrentHashMap<>();

    public SseEmitter register(UUID userId) {
        SseEmitter e = new SseEmitter(30 * 60 * 1000L); // the browser reconnects when it ends
        Set<SseEmitter> set = byUser.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet());
        if (set.size() >= MAX_PER_USER) set.stream().findFirst().ifPresent(old -> { set.remove(old); old.complete(); });
        set.add(e);
        Runnable drop = () -> { set.remove(e); if (set.isEmpty()) byUser.remove(userId, set); };
        e.onCompletion(drop); e.onTimeout(drop); e.onError(t -> drop.run());
        try { e.send(SseEmitter.event().name("ready").data("ok")); } catch (IOException ex) { drop.run(); }
        return e;
    }

    /** Sends after the surrounding transaction commits, so nobody is told about something that was rolled back. */
    public void afterCommit(UUID userId, Push p) {
        if (!byUser.containsKey(userId)) return;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { send(userId, p); }
            });
        } else {
            send(userId, p);
        }
    }

    private void send(UUID userId, Push p) {
        Set<SseEmitter> set = byUser.get(userId);
        if (set == null) return;
        for (SseEmitter e : set) {
            try { e.send(SseEmitter.event().name("notification").data(p)); } catch (IOException | IllegalStateException ex) { set.remove(e); }
        }
    }

    @Scheduled(fixedRate = 25000)
    void heartbeat() {
        byUser.forEach((id, set) -> { for (SseEmitter e : set) { try { e.send(SseEmitter.event().comment("keep-alive")); } catch (IOException | IllegalStateException ex) { set.remove(e); } } });
    }
}
