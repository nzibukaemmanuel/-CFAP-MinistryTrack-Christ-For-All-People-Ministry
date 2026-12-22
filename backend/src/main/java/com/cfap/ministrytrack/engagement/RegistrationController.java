package com.cfap.ministrytrack.engagement;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.auth.PasswordPolicy;
import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.notifications.Notifier;
import com.cfap.ministrytrack.roles.Role;
import com.cfap.ministrytrack.roles.RoleRepository;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Members ask for an account themselves; nobody can sign in until an administrator approves. The answer to a request is always the same
 * ("received"), whether or not the email already has an account, so the form cannot be used to find out who is registered.
 */
@RestController
@Tag(name = "Member registration")
public class RegistrationController {
    public record RegisterForm(@NotBlank @Size(max = 80) String firstName, @NotBlank @Size(max = 80) String lastName, @NotBlank @Email @Size(max = 160) String email,
                               @Size(max = 30) String phone, @NotBlank @Size(max = 128) String password, @NotNull Boolean consent,
                               @NotBlank String challengeToken, @NotBlank String challengeAnswer, String website) { }
    public record Registration(UUID userId, String name, String email, String phone, Instant requestedAt) { }
    public record Decision(@NotNull @Pattern(regexp = "APPROVE|DECLINE") String decision) { }

    private final JdbcTemplate jdbc;
    private final PublicGuard guard;
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;
    private final Notifier notifier;
    private final AuditService audit;

    public RegistrationController(JdbcTemplate jdbc, PublicGuard guard, UserRepository users, RoleRepository roles, PasswordEncoder encoder, Notifier notifier, AuditService audit) {
        this.jdbc = jdbc; this.guard = guard; this.users = users; this.roles = roles; this.encoder = encoder; this.notifier = notifier; this.audit = audit;
    }

    @PostMapping("/api/v1/public/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Ask for a member account (needs an administrator's approval before anyone can sign in)")
    @Transactional
    public ApiResponse<java.util.Map<String, Boolean>> register(@Valid @RequestBody RegisterForm f, HttpServletRequest req) {
        guard.limit(req.getRemoteAddr(), "register");
        guard.check(f.challengeToken(), f.challengeAnswer(), f.website());
        if (!Boolean.TRUE.equals(f.consent())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CONSENT_REQUIRED", "Please agree that the church may keep your details to manage your account");
        PasswordPolicy.require(f.password());
        String email = f.email().trim().toLowerCase();
        if (!users.existsByEmail(email)) {
            List<Role> member = roles.findByCodeIn(List.of("MINISTRY_MEMBER"));
            User u = new User(email, encoder.encode(f.password()), f.firstName().trim(), f.lastName().trim(), f.phone() == null || f.phone().isBlank() ? null : f.phone().trim());
            u.setEnabled(false);
            u.getRoles().addAll(member);
            users.saveAndFlush(u);
            jdbc.update("update users set registration_status = 'PENDING' where id = ?", u.getId());
            audit.record(u.getId(), email, "MEMBER_REGISTRATION_REQUESTED", "User", u.getId(), null);
            notifier.toPermission("USER_MANAGE", null, "REGISTRATION_REQUEST", "New account request", f.firstName().trim() + " " + f.lastName().trim() + " asked for an account.", "USER", u.getId());
        }
        return ApiResponse.ok(java.util.Map.of("received", true));
    }

    @GetMapping("/api/v1/registrations")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    @Operation(summary = "Account requests waiting for a decision")
    @Transactional(readOnly = true)
    public ApiResponse<List<Registration>> pending() {
        return ApiResponse.ok(jdbc.query("select id, first_name || ' ' || last_name, email, phone, created_at from users where registration_status = 'PENDING' order by created_at",
                (rs, i) -> new Registration(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant())));
    }

    @PostMapping("/api/v1/registrations/{id}/decision")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    @Operation(summary = "Approve (the person can sign in) or decline (the account stays switched off) an account request")
    @Transactional
    public ApiResponse<Void> decide(@PathVariable UUID id, @Valid @RequestBody Decision d) {
        boolean approve = "APPROVE".equals(d.decision());
        int n = jdbc.update("update users set registration_status = ?, enabled = ? where id = ? and registration_status = 'PENDING'", approve ? "APPROVED" : "DECLINED", approve, id);
        if (n == 0) throw new NotFoundException("Request not found");
        audit.record(approve ? "MEMBER_REGISTRATION_APPROVED" : "MEMBER_REGISTRATION_DECLINED", "User", id, null);
        return ApiResponse.ok(null);
    }
}
