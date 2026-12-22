package com.cfap.ministrytrack.ministries;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.members.MinistryMember;
import com.cfap.ministrytrack.members.MinistryMember.MemberRole;
import com.cfap.ministrytrack.members.MinistryMemberRepository;
import com.cfap.ministrytrack.ministries.MinistryDtos.*;
import com.cfap.ministrytrack.roles.Role;
import com.cfap.ministrytrack.security.SecurityUtils;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MinistryService {
    private final MinistryRepository ministries;
    private final MinistryCategoryRepository categories;
    private final MinistryMemberRepository members;
    private final UserRepository users;
    private final MinistryAccess access;
    private final AuditService audit;

    public MinistryService(MinistryRepository ministries, MinistryCategoryRepository categories, MinistryMemberRepository members,
                           UserRepository users, MinistryAccess access, AuditService audit) {
        this.ministries = ministries; this.categories = categories; this.members = members;
        this.users = users; this.access = access; this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page<MinistryDto> search(String q, String status, UUID categoryId, Pageable pageable) {
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        boolean all = access.viewAll();
        Specification<Ministry> spec = (root, query, cb) -> {
            var p = new ArrayList<Predicate>();
            if (!all) {
                // Only ministries the caller leads or is an active member of.
                Subquery<UUID> sq = query.subquery(UUID.class);
                Root<MinistryMember> m = sq.from(MinistryMember.class);
                sq.select(m.get("ministry").get("id")).where(cb.equal(m.get("user").get("id"), me), cb.isNull(m.get("leftOn")));
                p.add(cb.or(root.get("id").in(sq), cb.equal(root.get("leader").get("id"), me)));
            }
            if (q != null && !q.isBlank()) p.add(cb.like(cb.lower(root.get("name")), "%" + q.trim().toLowerCase() + "%"));
            if (status != null && !status.isBlank()) p.add(cb.equal(root.get("status"), parseStatus(status)));
            if (categoryId != null) p.add(cb.equal(root.get("category").get("id"), categoryId));
            return cb.and(p.toArray(new Predicate[0]));
        };
        Page<Ministry> page = ministries.findAll(spec, pageable);
        Map<UUID, Long> counts = counts(page.getContent());
        return page.map(m -> toDto(m, counts.getOrDefault(m.getId(), 0L)));
    }

    @Transactional(readOnly = true)
    public MinistryDto get(UUID id) {
        Ministry m = visible(id);
        return toDto(m, members.countByMinistryIdAndLeftOnIsNull(id));
    }

    @Transactional
    public MinistryDto create(CreateMinistry r) {
        String name = r.name().trim();
        if (ministries.existsByNameIgnoreCase(name)) throw new ApiException(HttpStatus.CONFLICT, "MINISTRY_NAME_IN_USE", "A department with this name already exists");
        Ministry m = new Ministry(name);
        m.setDescription(blank(r.description()));
        m.setPurpose(blank(r.purpose()));
        m.setEstablishedOn(r.establishedOn());
        m.setCategory(category(r.categoryId()));
        ministries.save(m);
        if (r.leaderId() != null) assignLeader(m, r.leaderId());
        audit.record("MINISTRY_CREATED", "Ministry", m.getId(), "name=" + name);
        return toDto(m, members.countByMinistryIdAndLeftOnIsNull(m.getId()));
    }

    @Transactional
    public MinistryDto update(UUID id, UpdateMinistry r) {
        Ministry m = find(id);
        String name = r.name().trim();
        if (ministries.existsByNameIgnoreCaseAndIdNot(name, id)) throw new ApiException(HttpStatus.CONFLICT, "MINISTRY_NAME_IN_USE", "A department with this name already exists");
        m.setName(name);
        m.setDescription(blank(r.description()));
        m.setPurpose(blank(r.purpose()));
        m.setEstablishedOn(r.establishedOn());
        m.setCategory(category(r.categoryId()));
        audit.record("MINISTRY_UPDATED", "Ministry", id, "name=" + name);
        return toDto(m, members.countByMinistryIdAndLeftOnIsNull(id));
    }

    /** The ministry's own leader may maintain its description and purpose; structural fields need MINISTRY_MANAGE. */
    @Transactional
    public MinistryDto updateProfile(UUID id, UpdateProfile r) {
        Ministry m = visible(id);
        if (!access.canManageMembers(m)) throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Only the department leader or an administrator can edit this department");
        m.setDescription(blank(r.description()));
        m.setPurpose(blank(r.purpose()));
        audit.record("MINISTRY_PROFILE_UPDATED", "Ministry", id, null);
        return toDto(m, members.countByMinistryIdAndLeftOnIsNull(id));
    }

    /** Deactivation hides nothing: all history (members, later activities and reports) stays intact. */
    @Transactional
    public MinistryDto setActive(UUID id, boolean active) {
        Ministry m = find(id);
        m.setStatus(active ? Ministry.Status.ACTIVE : Ministry.Status.INACTIVE);
        audit.record("MINISTRY_STATUS_CHANGED", "Ministry", id, "active=" + active);
        return toDto(m, members.countByMinistryIdAndLeftOnIsNull(id));
    }

    @Transactional
    public MinistryDto setLeader(UUID id, UUID leaderId) {
        Ministry m = find(id);
        if (leaderId == null) {
            demoteCurrentLeader(m);
            m.setLeader(null);
        } else {
            assignLeader(m, leaderId);
        }
        audit.record("MINISTRY_LEADER_CHANGED", "Ministry", id, "leader=" + leaderId);
        return toDto(m, members.countByMinistryIdAndLeftOnIsNull(id));
    }

    @Transactional(readOnly = true)
    public List<PersonRef> leaderCandidates(String q) {
        String like = "%" + (q == null ? "" : q.trim().toLowerCase()) + "%";
        return users.findLeaderCandidates(like, org.springframework.data.domain.PageRequest.of(0, 20, org.springframework.data.domain.Sort.by("lastName")))
                .stream().map(u -> new PersonRef(u.getId(), u.getFirstName() + " " + u.getLastName())).toList();
    }

    // ---- categories (reference data; editing needs SETTINGS_MANAGE at the controller) ----

    @Transactional(readOnly = true)
    public List<CategoryDto> categories() {
        return categories.findAllByOrderByNameAsc().stream().map(MinistryService::toDto).toList();
    }

    @Transactional
    public CategoryDto createCategory(CategoryRequest r) {
        if (categories.existsByNameIgnoreCase(r.name().trim())) throw new ApiException(HttpStatus.CONFLICT, "CATEGORY_NAME_IN_USE", "A category with this name already exists");
        MinistryCategory c = categories.save(new MinistryCategory(r.name().trim(), blank(r.description())));
        audit.record("MINISTRY_CATEGORY_CREATED", "MinistryCategory", c.getId(), "name=" + c.getName());
        return toDto(c);
    }

    @Transactional
    public CategoryDto updateCategory(UUID id, CategoryRequest r) {
        MinistryCategory c = categories.findById(id).orElseThrow(() -> new NotFoundException("Category not found"));
        c.setName(r.name().trim());
        c.setDescription(blank(r.description()));
        if (r.active() != null) c.setActive(r.active());
        audit.record("MINISTRY_CATEGORY_UPDATED", "MinistryCategory", id, "name=" + c.getName() + "; active=" + c.isActive());
        return toDto(c);
    }

    // ---- shared helpers (also used by the members service) ----

    /** Loads a ministry the caller may see; otherwise 404 so other ministries' existence is not revealed. */
    @Transactional(readOnly = true)
    public Ministry visible(UUID id) {
        Ministry m = find(id);
        if (!access.canView(m)) throw new NotFoundException("Department not found");
        return m;
    }

    Ministry find(UUID id) { return ministries.findById(id).orElseThrow(() -> new NotFoundException("Department not found")); }

    private void assignLeader(Ministry m, UUID leaderId) {
        User u = users.findById(leaderId).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_USER", "Leader account not found"));
        if (!u.isEnabled()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "USER_DEACTIVATED", "A deactivated user cannot lead a department");
        if (u.getRoles().stream().map(Role::getCode).noneMatch("MINISTRY_LEADER"::equals)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "LEADER_ROLE_REQUIRED", "The user must have the Department Leader role to lead a department");
        }
        demoteCurrentLeader(m);
        m.setLeader(u);
        members.findByMinistryIdAndUserId(m.getId(), u.getId()).ifPresentOrElse(mm -> {
            if (!mm.isActive()) mm.rejoin(MemberRole.LEADER); else mm.setMemberRole(MemberRole.LEADER);
        }, () -> members.save(new MinistryMember(m, u, MemberRole.LEADER)));
    }

    private void demoteCurrentLeader(Ministry m) {
        if (m.getLeader() == null) return;
        members.findByMinistryIdAndUserId(m.getId(), m.getLeader().getId())
                .filter(mm -> mm.getMemberRole() == MemberRole.LEADER).ifPresent(mm -> mm.setMemberRole(MemberRole.MEMBER));
    }

    private MinistryCategory category(UUID id) {
        if (id == null) return null;
        return categories.findById(id).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_CATEGORY", "Category not found"));
    }

    private Map<UUID, Long> counts(List<Ministry> list) {
        Map<UUID, Long> out = new HashMap<>();
        if (list.isEmpty()) return out;
        for (Object[] row : members.countActiveByMinistry(list.stream().map(Ministry::getId).toList())) out.put((UUID) row[0], (Long) row[1]);
        return out;
    }

    private MinistryDto toDto(Ministry m, long memberCount) {
        User l = m.getLeader();
        MinistryCategory c = m.getCategory();
        return new MinistryDto(m.getId(), m.getName(), m.getDescription(), m.getPurpose(),
                c == null ? null : c.getId(), c == null ? null : c.getName(),
                l == null ? null : new PersonRef(l.getId(), l.getFirstName() + " " + l.getLastName()),
                m.getEstablishedOn(), m.getStatus().name(), memberCount, m.getCreatedAt(),
                access.manage(), access.canManageMembers(m));
    }

    private static CategoryDto toDto(MinistryCategory c) { return new CategoryDto(c.getId(), c.getName(), c.getDescription(), c.isActive()); }

    private static Ministry.Status parseStatus(String s) {
        try { return Ministry.Status.valueOf(s.toUpperCase()); }
        catch (IllegalArgumentException e) { throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATUS", "Status must be ACTIVE or INACTIVE"); }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
