package com.cfap.ministrytrack.auth;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.roles.RoleRepository;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Creates the first System Administrator from environment variables, only when no users exist. */
@Component
public class BootstrapAdmin implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(BootstrapAdmin.class);
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final AuthProperties props;

    public BootstrapAdmin(UserRepository users, RoleRepository roles, PasswordEncoder encoder, AuditService audit, AuthProperties props) {
        this.users = users; this.roles = roles; this.encoder = encoder; this.audit = audit; this.props = props;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String email = props.bootstrapAdminEmail(), password = props.bootstrapAdminPassword();
        if (email == null || email.isBlank() || password == null || password.isBlank()) return;
        if (users.count() > 0) return;
        PasswordPolicy.require(password);
        User u = new User(email, encoder.encode(password), "System", "Administrator", null);
        u.setMustChangePassword(true);
        u.getRoles().addAll(roles.findByCodeIn(java.util.List.of("SYSTEM_ADMIN")));
        users.save(u);
        audit.record(null, "bootstrap", "USER_CREATED", "User", u.getId(), "Bootstrap administrator");
        log.info("Bootstrap administrator {} created; password change required at first sign-in", u.getEmail());
    }
}
