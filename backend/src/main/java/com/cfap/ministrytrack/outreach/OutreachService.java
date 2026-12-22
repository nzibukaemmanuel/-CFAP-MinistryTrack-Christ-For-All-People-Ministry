package com.cfap.ministrytrack.outreach;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.activities.ActivityRepository;
import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.ministries.MinistryAccess;
import com.cfap.ministrytrack.ministries.MinistryDtos.PersonRef;
import com.cfap.ministrytrack.ministries.MinistryRepository;
import com.cfap.ministrytrack.outreach.OutreachDtos.*;
import com.cfap.ministrytrack.security.SecurityUtils;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Outreach and spiritual-development impact, recorded as aggregate indicators only.
 * Submitted by the ministry leader (OUTREACH_SUBMIT); visible to that leader and to church leadership (ANALYTICS_CHURCH).
 * The System Administrator has no access. Confidential narratives are shown only to their author and church leadership.
 */
@Service
public class OutreachService {
    /** Controlled vocabulary: keeps the data aggregate and comparable. Nothing here identifies a person. */
    static final Map<String, IndicatorDto> INDICATORS = new LinkedHashMap<>();
    static {
        add("PEOPLE_REACHED", "People reached", OutreachRecord.Type.OUTREACH);
        add("DECISIONS_FOR_CHRIST", "Decisions for Christ", OutreachRecord.Type.OUTREACH);
        add("FOLLOW_UPS_DONE", "Follow-ups completed", OutreachRecord.Type.OUTREACH);
        add("FAMILIES_SUPPORTED", "Families supported", OutreachRecord.Type.OUTREACH);
        add("COMMUNITY_EVENTS", "Community events held", OutreachRecord.Type.OUTREACH);
        add("TESTIMONIES", "Testimonies shared", OutreachRecord.Type.OUTREACH);
        add("BIBLE_STUDY_PARTICIPANTS", "Bible study participants", OutreachRecord.Type.SPIRITUAL_DEVELOPMENT);
        add("PRAYER_MEETINGS", "Prayer meetings held", OutreachRecord.Type.SPIRITUAL_DEVELOPMENT);
        add("DISCIPLESHIP_GROUPS", "Discipleship groups running", OutreachRecord.Type.SPIRITUAL_DEVELOPMENT);
        add("BAPTISMS", "Baptisms", OutreachRecord.Type.SPIRITUAL_DEVELOPMENT);
        add("TRAINING_SESSIONS", "Training sessions held", OutreachRecord.Type.SPIRITUAL_DEVELOPMENT);
        add("NEW_BELIEVERS_CLASSES", "New believers' class participants", OutreachRecord.Type.SPIRITUAL_DEVELOPMENT);
    }

    private static void add(String code, String label, OutreachRecord.Type type) { INDICATORS.put(code, new IndicatorDto(code, label, type.name())); }

    private final OutreachRepository records;
    private final MinistryRepository ministries;
    private final ActivityRepository activities;
    private final UserRepository users;
    private final MinistryAccess ministryAccess;
    private final AuditService audit;

    public OutreachService(OutreachRepository records, MinistryRepository ministries, ActivityRepository activities, UserRepository users,
                           MinistryAccess ministryAccess, AuditService audit) {
        this.records = records; this.ministries = ministries; this.activities = activities; this.users = users; this.ministryAccess = ministryAccess; this.audit = audit;
    }

    public List<IndicatorDto> indicators() { return List.copyOf(INDICATORS.values()); }

    @Transactional(readOnly = true)
    public Page<OutreachDto> list(UUID ministryId, String type, Pageable pageable) {
        Ministry m = viewable(ministryId);
        OutreachRecord.Type t = null;
        if (type != null && !type.isBlank()) {
            try { t = OutreachRecord.Type.valueOf(type.trim().toUpperCase()); }
            catch (IllegalArgumentException e) { throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TYPE", "Unknown record type"); }
        }
        return records.findForMinistry(m.getId(), t, pageable).map(this::dto);
    }

    @Transactional
    public OutreachDto submit(UUID ministryId, OutreachForm f) {
        Ministry m = ministries.findById(ministryId).orElseThrow(() -> new NotFoundException("Department not found"));
        if (!ministryAccess.canView(m)) throw new NotFoundException("Department not found");
        if (!SecurityUtils.hasAuthority("OUTREACH_SUBMIT") || !ministryAccess.isLeader(m)) throw denied();
        IndicatorDto ind = INDICATORS.get(f.indicator());
        if (ind == null) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "UNKNOWN_INDICATOR", "Choose one of the listed indicators");
        if (!ind.type().equals(f.type().name())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INDICATOR_TYPE_MISMATCH", "This indicator belongs to a different record type");
        if (f.periodEnd().isBefore(f.periodStart())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_PERIOD", "The period end cannot be before its start");
        if (f.periodEnd().isAfter(LocalDate.now())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PERIOD_IN_FUTURE", "The period cannot end in the future");
        String narrative = f.narrative() == null || f.narrative().isBlank() ? null : f.narrative().trim();
        if (f.quantity() == null && narrative == null) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CONTENT_REQUIRED", "Provide a quantity, a narrative, or both");
        if (Boolean.TRUE.equals(f.confidential()) && narrative == null) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "NARRATIVE_REQUIRED", "A confidential record needs a narrative");
        OutreachRecord r = new OutreachRecord(m, users.findById(SecurityUtils.currentUserId().orElseThrow()).orElseThrow());
        if (f.activityId() != null) {
            Activity a = activities.findById(f.activityId()).orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_ACTIVITY", "Unknown activity"));
            if (!a.getMinistry().getId().equals(m.getId())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_ACTIVITY", "The activity belongs to another department");
            r.setActivity(a);
        }
        r.setRecordType(f.type()); r.setIndicator(f.indicator()); r.setPeriodStart(f.periodStart()); r.setPeriodEnd(f.periodEnd());
        r.setQuantity(f.quantity()); r.setNarrative(narrative); r.setConfidential(Boolean.TRUE.equals(f.confidential()));
        records.save(r);
        audit.record("OUTREACH_RECORDED", "OUTREACH_RECORD", r.getId(), m.getName() + ": " + f.indicator() + (f.quantity() == null ? "" : " = " + f.quantity()));
        return dto(r);
    }

    @Transactional
    public OutreachDto voidRecord(UUID id, VoidRequest v) {
        OutreachRecord r = records.findById(id).orElseThrow(() -> new NotFoundException("Record not found"));
        viewable(r.getMinistry().getId());
        if (!canVoid(r)) {
            if (r.isVoided()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ALREADY_VOIDED", "This record is already voided");
            throw denied();
        }
        r.voidIt(users.findById(SecurityUtils.currentUserId().orElseThrow()).orElseThrow(), v.reason().trim());
        audit.record("OUTREACH_VOIDED", "OUTREACH_RECORD", r.getId(), r.getIndicator() + ": " + r.getVoidReason());
        return dto(r);
    }

    @Transactional(readOnly = true)
    public Summary ministrySummary(UUID ministryId, LocalDate from, LocalDate to) {
        Ministry m = viewable(ministryId);
        LocalDate f = from == null ? LocalDate.of(1900, 1, 1) : from, t = to == null ? LocalDate.of(2999, 12, 31) : to;
        return new Summary(from, to, totals(records.totalsForMinistry(m.getId(), f, t)), List.of());
    }

    @Transactional(readOnly = true)
    public Summary churchSummary(LocalDate from, LocalDate to) {
        if (!SecurityUtils.hasAuthority("ANALYTICS_CHURCH")) throw denied();
        LocalDate f = from == null ? LocalDate.of(1900, 1, 1) : from, t = to == null ? LocalDate.of(2999, 12, 31) : to;
        List<MinistryTotal> by = new ArrayList<>();
        for (Object[] r : records.totalsByMinistry(f, t)) {
            by.add(new MinistryTotal((UUID) r[0], (String) r[1], (String) r[2], label((String) r[2]), ((Number) r[3]).longValue()));
        }
        return new Summary(from, to, totals(records.totalsChurch(f, t)), by);
    }

    // ---- helpers -------------------------------------------------------------------------------------------------

    private static ApiException denied() { return new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You do not have access to this information"); }

    private static String label(String code) { IndicatorDto d = INDICATORS.get(code); return d == null ? code : d.label(); }

    private static List<Total> totals(List<Object[]> rows) {
        return rows.stream().map(r -> new Total(((OutreachRecord.Type) r[0]).name(), (String) r[1], label((String) r[1]), ((Number) r[2]).longValue(), ((Number) r[3]).longValue())).toList();
    }

    private boolean church() { return SecurityUtils.hasAuthority("ANALYTICS_CHURCH"); }

    /** The ministry's own leader (with outreach permission) or church leadership; everyone else gets 403. */
    private Ministry viewable(UUID ministryId) {
        Ministry m = ministries.findById(ministryId).orElseThrow(() -> new NotFoundException("Department not found"));
        boolean leader = SecurityUtils.hasAuthority("OUTREACH_SUBMIT") && ministryAccess.isLeader(m);
        if (!leader && !church()) throw denied();
        return m;
    }

    private boolean canVoid(OutreachRecord r) {
        UUID me = SecurityUtils.currentUserId().orElse(null);
        return !r.isVoided() && me != null && (r.getSubmittedBy().getId().equals(me) || church());
    }

    private OutreachDto dto(OutreachRecord r) {
        UUID me = SecurityUtils.currentUserId().orElse(null);
        boolean hidden = r.isConfidential() && !church() && !r.getSubmittedBy().getId().equals(me);
        User u = r.getSubmittedBy();
        return new OutreachDto(r.getId(), r.getMinistry().getId(), r.getRecordType().name(), r.getIndicator(), label(r.getIndicator()), r.getPeriodStart(), r.getPeriodEnd(),
                r.getQuantity(), hidden ? null : r.getNarrative(), hidden && r.getNarrative() != null, r.isConfidential(),
                r.getActivity() == null ? null : r.getActivity().getId(), r.getActivity() == null ? null : r.getActivity().getTitle(),
                new PersonRef(u.getId(), u.getFirstName() + " " + u.getLastName()), r.getCreatedAt(), r.isVoided(), r.getVoidReason(), canVoid(r));
    }
}
