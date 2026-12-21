package com.cfap.ministrytrack.users;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.auth.PasswordPolicy;
import com.cfap.ministrytrack.auth.RefreshSessionRepository;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.roles.Role;
import com.cfap.ministrytrack.roles.RoleRepository;
import com.cfap.ministrytrack.security.SecurityUtils;
import com.cfap.ministrytrack.users.UserRequests.CreatedUser;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {
    private static final String ADMIN = "SYSTEM_ADMIN";

    private final UserRepository users;
    private final RoleRepository roles;
    private final RefreshSessionRepository sessions;
    private final PasswordEncoder encoder;
    private final AuditService audit;

    public UserService(UserRepository users, RoleRepository roles, RefreshSessionRepository sessions,
                       PasswordEncoder encoder, AuditService audit) {
        this.users = users; this.roles = roles; this.sessions = sessions; this.encoder = encoder; this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page<UserDto> search(String q, Boolean enabled, String role, Pageable pageable) {
        Specification<User> spec = (root, query, cb) -> {
            var p = new ArrayList<Predicate>();
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase() + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("email")), like), cb.like(cb.lower(root.get("firstName")), like),
                        cb.like(cb.lower(root.get("lastName")), like)));
            }
            if (enabled != null) p.add(cb.equal(root.get("enabled"), enabled));
            if (role != null && !role.isBlank()) {
                query.distinct(true);
                p.add(cb.equal(root.join("roles").get("code"), role));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        return users.findAll(spec, pageable).map(UserDto::from);
    }

    @Transactional(readOnly = true)
    public UserDto get(UUID id) { return UserDto.from(find(id)); }

    @Transactional
    public CreatedUser create(UserRequests.CreateUser r) {
        String email = r.email().trim().toLowerCase();
        if (users.existsByEmail(email)) throw new ApiException(HttpStatus.CONFLICT, "EMAIL_IN_USE", "A user with this email already exists");
        Set<Role> assigned = resolveRoles(r.roles());
        String temp = PasswordPolicy.generate();
        User u = new User(email, encoder.encode(temp), r.firstName().trim(), r.lastName().trim(), blankToNull(r.phone()));
        u.setMustChangePassword(true);
        u.getRoles().addAll(assigned);
        users.save(u);
        audit.record("USER_CREATED", "User", u.getId(), "email=" + email + "; roles=" + codes(assigned));
        return new CreatedUser(UserDto.from(u), temp);
    }

    @Transactional
    public UserDto update(UUID id, UserRequests.UpdateUser r) {
        User u = find(id);
        u.setFirstName(r.firstName().trim());
        u.setLastName(r.lastName().trim());
        u.setPhone(blankToNull(r.phone()));
        audit.record("USER_UPDATED", "User", id, "profile fields changed");
        return UserDto.from(u);
    }

    @Transactional
    public UserDto updateProfile(UUID id, String first, String last, String phone) {
        User u = find(id);
        u.setFirstName(first.trim());
        u.setLastName(last.trim());
        u.setPhone(blankToNull(phone));
        audit.record("PROFILE_UPDATED", "User", id, null);
        return UserDto.from(u);
    }

    @Transactional
    public UserDto setEnabled(UUID id, boolean enabled) {
        User u = find(id);
        if (!enabled) {
            if (id.equals(SecurityUtils.currentUserId().orElse(null))) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CANNOT_DEACTIVATE_SELF", "You cannot deactivate your own account");
            }
            guardLastAdmin(u, null);
        }
        u.setEnabled(enabled);
        if (enabled) u.clearLockout(); else sessions.revokeAllForUser(id);
        audit.record("USER_STATUS_CHANGED", "User", id, "enabled=" + enabled);
        return UserDto.from(u);
    }

    @Transactional
    public UserDto setRoles(UUID id, Set<String> roleCodes) {
        User u = find(id);
        Set<Role> next = resolveRoles(roleCodes);
        guardLastAdmin(u, next);
        if (id.equals(SecurityUtils.currentUserId().orElse(null)) && u.getRoles().stream().anyMatch(r -> r.getCode().equals(ADMIN))
                && next.stream().noneMatch(r -> r.getCode().equals(ADMIN))) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CANNOT_REMOVE_OWN_ADMIN", "You cannot remove your own administrator role");
        }
        String before = codes(u.getRoles());
        u.getRoles().clear();
        u.getRoles().addAll(next);
        audit.record("USER_ROLES_CHANGED", "User", id, "from=" + before + "; to=" + codes(next));
        return UserDto.from(u);
    }

    /** Never allow the system to be left without an enabled administrator. */
    private void guardLastAdmin(User u, Set<Role> newRoles) {
        boolean isEnabledAdmin = u.isEnabled() && u.getRoles().stream().anyMatch(r -> r.getCode().equals(ADMIN));
        boolean staysAdmin = newRoles != null && newRoles.stream().anyMatch(r -> r.getCode().equals(ADMIN));
        if (isEnabledAdmin && !staysAdmin && users.countEnabledWithRole(ADMIN) <= 1) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "LAST_ADMIN", "At least one active System Administrator is required");
        }
    }

    private Set<Role> resolveRoles(Set<String> codes) {
        Set<Role> found = Set.copyOf(roles.findByCodeIn(codes));
        if (found.size() != codes.size()) throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_ROLE", "One or more roles do not exist");
        return found;
    }

    private User find(UUID id) { return users.findById(id).orElseThrow(() -> new NotFoundException("User not found")); }
    private static String codes(Set<Role> r) { return r.stream().map(Role::getCode).sorted().collect(Collectors.joining(",")); }
    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
