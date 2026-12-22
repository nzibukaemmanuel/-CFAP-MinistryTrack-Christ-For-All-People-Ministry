package com.cfap.ministrytrack.objectives;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.activities.ActivityRepository;
import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.members.MinistryMember;
import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.ministries.MinistryAccess;
import com.cfap.ministrytrack.ministries.MinistryDtos.PersonRef;
import com.cfap.ministrytrack.ministries.MinistryRepository;
import com.cfap.ministrytrack.objectives.ObjectiveDtos.*;
import com.cfap.ministrytrack.security.SecurityUtils;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Church and ministry objectives, their performance indicators, and the append-only measurement history. */
@Service
public class ObjectiveService {
    private final ObjectiveRepository objectives;
    private final IndicatorRepository indicators;
    private final MeasurementRepository measurements;
    private final MinistryRepository ministries;
    private final ActivityRepository activities;
    private final UserRepository users;
    private final MinistryAccess ministryAccess;
    private final ObjectiveAccess access;
    private final AuditService audit;

    public ObjectiveService(ObjectiveRepository objectives, IndicatorRepository indicators, MeasurementRepository measurements,
                            MinistryRepository ministries, ActivityRepository activities, UserRepository users,
                            MinistryAccess ministryAccess, ObjectiveAccess access, AuditService audit) {
        this.objectives = objectives; this.indicators = indicators; this.measurements = measurements; this.ministries = ministries;
        this.activities = activities; this.users = users; this.ministryAccess = ministryAccess; this.access = access; this.audit = audit;
    }

    // ---- queries -------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Page<Summary> search(String q, String scope, UUID ministryId, String status, Pageable pageable) {
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        boolean all = ministryAccess.viewAll();
        Objective.Scope sc = parse(Objective.Scope.class, scope, "INVALID_SCOPE");
        Objective.Status st = parse(Objective.Status.class, status, "INVALID_STATUS");
        Specification<Objective> spec = (root, query, cb) -> {
            var p = new ArrayList<Predicate>();
            if (!all) {
                Subquery<UUID> mem = query.subquery(UUID.class);
                Root<MinistryMember> mm = mem.from(MinistryMember.class);
                mem.select(mm.get("ministry").get("id")).where(cb.equal(mm.get("user").get("id"), me), cb.isNull(mm.get("leftOn")));
                p.add(cb.or(cb.equal(root.get("scope"), Objective.Scope.CHURCH), root.get("ministry").get("id").in(mem),
                        cb.equal(root.get("ministry").get("leader").get("id"), me)));
            }
            if (q != null && !q.isBlank()) p.add(cb.like(cb.lower(root.get("title")), "%" + q.trim().toLowerCase() + "%"));
            if (sc != null) p.add(cb.equal(root.get("scope"), sc));
            if (ministryId != null) p.add(cb.equal(root.get("ministry").get("id"), ministryId));
            if (st != null) p.add(cb.equal(root.get("status"), st));
            return cb.and(p.toArray(new Predicate[0]));
        };
        Page<Objective> page = objectives.findAll(spec, pageable);
        Map<UUID, List<IndicatorDto>> byObjective = indicatorDtos(page.getContent().stream().map(Objective::getId).toList());
        return page.map(o -> summary(o, byObjective.getOrDefault(o.getId(), List.of())));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) { return detail(visible(id)); }

    // ---- objectives ----------------------------------------------------------------------------------------------

    @Transactional
    public Detail create(ObjectiveForm f) {
        checkDates(f);
        Ministry m = null;
        if (f.scope() == Objective.Scope.MINISTRY) {
            if (f.ministryId() == null) throw new ApiException(HttpStatus.BAD_REQUEST, "MINISTRY_REQUIRED", "A department objective needs a department");
            m = ministries.findById(f.ministryId()).orElseThrow(() -> new NotFoundException("Department not found"));
            if (!ministryAccess.canView(m)) throw new NotFoundException("Department not found");
            if (!m.isActive()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MINISTRY_INACTIVE", "The department is inactive");
        } else if (f.ministryId() != null || f.parentId() != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CHURCH_OBJECTIVE", "A church objective has no department or parent");
        }
        User me = users.getReferenceById(SecurityUtils.currentUserId().orElseThrow());
        Objective o = new Objective(f.scope(), m, me);
        if (!access.canManage(o)) throw denied();
        apply(o, f);
        o.setStatus(f.status() == null ? Objective.Status.ACTIVE : f.status());
        if (o.getStatus() != Objective.Status.DRAFT && o.getStatus() != Objective.Status.ACTIVE) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_STATUS", "A new objective starts as draft or active");
        }
        objectives.save(o);
        audit.record("OBJECTIVE_CREATED", "OBJECTIVE", o.getId(), o.getTitle());
        return detail(o);
    }

    @Transactional
    public Detail update(UUID id, ObjectiveForm f) {
        Objective o = manageable(id);
        checkDates(f);
        if (f.scope() != o.getScope() || !Objects.equals(f.ministryId(), o.getMinistry() == null ? null : o.getMinistry().getId())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SCOPE_FIXED", "An objective cannot change scope or department");
        }
        apply(o, f);
        audit.record("OBJECTIVE_UPDATED", "OBJECTIVE", o.getId(), o.getTitle());
        return detail(o);
    }

    @Transactional
    public Detail setStatus(UUID id, Objective.Status next) {
        Objective o = manageable(id);
        Objective.Status cur = o.getStatus();
        boolean ok = switch (cur) {
            case DRAFT -> next == Objective.Status.ACTIVE || next == Objective.Status.CLOSED;
            case ACTIVE -> next == Objective.Status.ACHIEVED || next == Objective.Status.CLOSED;
            case ACHIEVED -> next == Objective.Status.CLOSED || next == Objective.Status.ACTIVE;
            case CLOSED -> false;
        };
        if (!ok) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ILLEGAL_TRANSITION", "An objective that is " + cur + " cannot become " + next);
        o.setStatus(next);
        audit.record("OBJECTIVE_STATUS", "OBJECTIVE", o.getId(), cur + " -> " + next);
        return detail(o);
    }

    // ---- indicators and measurements -----------------------------------------------------------------------------

    @Transactional
    public Detail addIndicator(UUID objectiveId, IndicatorForm f) {
        Objective o = manageable(objectiveId);
        Indicator i = new Indicator(o, f.name().trim(), f.type());
        applyIndicator(i, f);
        indicators.save(i);
        audit.record("INDICATOR_CREATED", "OBJECTIVE", o.getId(), i.getName());
        return detail(o);
    }

    @Transactional
    public Detail updateIndicator(UUID objectiveId, UUID indicatorId, IndicatorForm f) {
        Objective o = manageable(objectiveId);
        Indicator i = indicator(o, indicatorId);
        if (f.type() != i.getMeasurementType()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "TYPE_FIXED", "The measurement type cannot change");
        i.setName(f.name().trim());
        applyIndicator(i, f);
        if (f.active() != null) i.setActive(f.active()); // indicators are deactivated, never deleted: their history stays
        audit.record("INDICATOR_UPDATED", "OBJECTIVE", o.getId(), i.getName());
        return detail(o);
    }

    @Transactional
    public Detail record(UUID objectiveId, UUID indicatorId, MeasurementForm f) {
        Objective o = manageable(objectiveId);
        Indicator i = indicator(o, indicatorId);
        if (!i.isActive()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INDICATOR_INACTIVE", "This indicator is no longer measured");
        boolean qualitative = i.getMeasurementType() == Indicator.Type.QUALITATIVE;
        if (qualitative && f.rating() == null) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "RATING_REQUIRED", "Choose a rating for a qualitative indicator");
        if (!qualitative && f.value() == null) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALUE_REQUIRED", "Enter the measured value");
        if (!qualitative && f.value().signum() < 0) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_VALUE", "The value cannot be negative");
        Measurement replaced = null;
        if (f.supersedesId() != null) {
            replaced = measurements.findById(f.supersedesId()).filter(m -> m.getIndicator().getId().equals(i.getId()))
                    .orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "UNKNOWN_MEASUREMENT", "The measurement to correct was not found on this indicator"));
            if (measurements.existsBySupersedesId(replaced.getId())) throw new ApiException(HttpStatus.CONFLICT, "ALREADY_CORRECTED", "That measurement has already been corrected");
        }
        Activity activity = null;
        if (f.activityId() != null) {
            activity = activities.findById(f.activityId()).orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "UNKNOWN_ACTIVITY", "Activity not found"));
            if (o.getScope() == Objective.Scope.MINISTRY && !activity.getMinistry().getId().equals(o.getMinistry().getId())) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACTIVITY_MISMATCH", "The activity belongs to a different department");
            }
        }
        User me = users.getReferenceById(SecurityUtils.currentUserId().orElseThrow());
        measurements.save(new Measurement(i, f.measuredOn(), qualitative ? null : f.value(), qualitative ? f.rating() : null,
                f.notes() == null || f.notes().isBlank() ? null : f.notes().trim(), activity, replaced, me));
        audit.record("INDICATOR_MEASURED", "OBJECTIVE", o.getId(), i.getName());
        return detail(o);
    }

    // ---- internals -----------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Objective visible(UUID id) {
        Objective o = objectives.findById(id).orElseThrow(() -> new NotFoundException("Objective not found"));
        if (!access.canView(o)) throw new NotFoundException("Objective not found");
        return o;
    }

    private Objective manageable(UUID id) {
        Objective o = visible(id);
        if (!access.canManage(o)) throw denied();
        if (o.getStatus() == Objective.Status.CLOSED) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "OBJECTIVE_CLOSED", "A closed objective cannot be changed");
        return o;
    }

    private Indicator indicator(Objective o, UUID id) {
        return indicators.findById(id).filter(i -> i.getObjective().getId().equals(o.getId())).orElseThrow(() -> new NotFoundException("Indicator not found"));
    }

    private void apply(Objective o, ObjectiveForm f) {
        o.setTitle(f.title().trim());
        o.setDescription(blank(f.description()));
        o.setExpectedOutcomes(blank(f.expectedOutcomes()));
        o.setStartDate(f.startDate());
        o.setEndDate(f.endDate());
        if (f.parentId() != null) {
            if (o.getScope() != Objective.Scope.MINISTRY) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PARENT", "Only a department objective can support a church objective");
            Objective p = objectives.findById(f.parentId()).orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "UNKNOWN_PARENT", "Parent objective not found"));
            if (p.getScope() != Objective.Scope.CHURCH) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_PARENT", "The parent must be a church objective");
            if (p.getStatus() == Objective.Status.CLOSED) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PARENT_CLOSED", "The parent objective is closed");
            o.setParent(p);
        } else {
            o.setParent(null);
        }
    }

    private void applyIndicator(Indicator i, IndicatorForm f) {
        boolean qualitative = f.type() == Indicator.Type.QUALITATIVE;
        i.setUnit(blank(f.unit()));
        i.setLowerIsBetter(Boolean.TRUE.equals(f.lowerIsBetter()));
        if (qualitative) { i.setTargetValue(null); i.setBaselineValue(java.math.BigDecimal.ZERO); return; }
        if (f.target() == null) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "TARGET_REQUIRED", "A measurable indicator needs a target");
        var baseline = f.baseline() == null ? java.math.BigDecimal.ZERO : f.baseline();
        int cmp = f.target().compareTo(baseline);
        if (cmp == 0 || (i.isLowerIsBetter() ? cmp > 0 : cmp < 0)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_TARGET",
                    i.isLowerIsBetter() ? "For a lower-is-better indicator the target must be below the baseline" : "The target must be above the baseline");
        }
        i.setTargetValue(f.target());
        i.setBaselineValue(baseline);
    }

    private static void checkDates(ObjectiveForm f) {
        if (f.endDate().isBefore(f.startDate())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_DATES", "The end date must not be before the start date");
    }

    private Detail detail(Objective o) {
        List<IndicatorDto> inds = indicatorDtos(List.of(o.getId())).getOrDefault(o.getId(), List.of());
        List<Ref> kids = o.getScope() == Objective.Scope.CHURCH
                ? objectives.findAll((r, q, cb) -> cb.equal(r.get("parent").get("id"), o.getId())).stream().filter(access::canView).map(c -> new Ref(c.getId(), c.getTitle())).toList()
                : List.of();
        return new Detail(summary(o, inds), o.getDescription(), o.getExpectedOutcomes(), inds, kids);
    }

    private Summary summary(Objective o, List<IndicatorDto> inds) {
        List<Double> live = inds.stream().filter(IndicatorDto::active).map(IndicatorDto::progressPercent).toList();
        Ministry m = o.getMinistry();
        Objective p = o.getParent();
        return new Summary(o.getId(), o.getScope().name(), m == null ? null : m.getId(), m == null ? null : m.getName(),
                p == null ? null : new Ref(p.getId(), p.getTitle()), o.getTitle(), o.getStatus().name(), o.getStartDate(), o.getEndDate(),
                IndicatorProgress.average(live), (int) inds.stream().filter(IndicatorDto::active).count(), access.canManage(o) && o.getStatus() != Objective.Status.CLOSED);
    }

    /** Indicators with their measurement history and computed progress, grouped by objective. */
    private Map<UUID, List<IndicatorDto>> indicatorDtos(Collection<UUID> objectiveIds) {
        if (objectiveIds.isEmpty()) return Map.of();
        List<Indicator> list = indicators.findByObjectiveIdInOrderByCreatedAtAsc(objectiveIds);
        if (list.isEmpty()) return Map.of();
        Map<UUID, List<Measurement>> byIndicator = measurements.findForIndicators(list.stream().map(Indicator::getId).toList()).stream()
                .collect(Collectors.groupingBy(m -> m.getIndicator().getId()));
        Map<UUID, List<IndicatorDto>> result = new HashMap<>();
        for (Indicator i : list) {
            List<Measurement> ms = byIndicator.getOrDefault(i.getId(), List.of());
            Set<UUID> replaced = ms.stream().map(Measurement::getSupersedes).filter(Objects::nonNull).map(Measurement::getId).collect(Collectors.toSet());
            Measurement latest = ms.stream().filter(m -> !replaced.contains(m.getId())).findFirst().orElse(null); // ms is newest first
            result.computeIfAbsent(i.getObjective().getId(), k -> new ArrayList<>()).add(new IndicatorDto(i.getId(), i.getName(), i.getMeasurementType().name(),
                    i.getUnit(), i.getTargetValue(), i.getBaselineValue(), i.isLowerIsBetter(), i.isActive(), IndicatorProgress.of(i, latest),
                    latest == null ? null : dto(latest, false), ms.stream().map(m -> dto(m, replaced.contains(m.getId()))).toList()));
        }
        return result;
    }

    private static MeasurementDto dto(Measurement m, boolean superseded) {
        return new MeasurementDto(m.getId(), m.getMeasuredOn(), m.getActualValue(), m.getRating() == null ? null : m.getRating().name(), m.getNotes(),
                m.getActivity() == null ? null : m.getActivity().getId(), m.getSupersedes() == null ? null : m.getSupersedes().getId(), superseded,
                new PersonRef(m.getRecordedBy().getId(), m.getRecordedBy().getFirstName() + " " + m.getRecordedBy().getLastName()), m.getRecordedAt());
    }

    private static ApiException denied() { return new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You are not allowed to change this objective"); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static <E extends Enum<E>> E parse(Class<E> type, String s, String code) {
        if (s == null || s.isBlank()) return null;
        try { return Enum.valueOf(type, s.trim().toUpperCase()); }
        catch (IllegalArgumentException e) { throw new ApiException(HttpStatus.BAD_REQUEST, code, "Unknown value: " + s); }
    }
}
