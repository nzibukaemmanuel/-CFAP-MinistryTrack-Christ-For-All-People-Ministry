package com.cfap.ministrytrack.audit;

import com.cfap.ministrytrack.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Writes audit entries in the caller's transaction, so an audited change and its log commit or roll back together. */
@Service
public class AuditService {
    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) { this.repository = repository; }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(String action, String entityType, Object entityId, String details) {
        record(SecurityUtils.currentUserId().orElse(null), SecurityUtils.currentEmail().orElse(null),
                action, entityType, entityId, details);
    }

    /** For flows where the actor is not yet authenticated (login, password reset). */
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(UUID actorId, String actorEmail, String action, String entityType, Object entityId, String details) {
        repository.save(new AuditLog(actorId, actorEmail, action, entityType,
                entityId == null ? null : entityId.toString(),
                details != null && details.length() > 4000 ? details.substring(0, 4000) : details, clientIp()));
    }

    public static String clientIp() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            HttpServletRequest r = sra.getRequest();
            return r.getRemoteAddr(); // forward-headers-strategy=framework makes this the real client address
        }
        return null;
    }
}
