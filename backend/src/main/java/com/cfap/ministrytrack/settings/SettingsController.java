package com.cfap.ministrytrack.settings;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Church name, product name, brand colours and currency. Editing needs SETTINGS_MANAGE; every change is audited. */
@RestController
@RequestMapping("/api/v1/settings")
@Tag(name = "Settings")
@PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
public class SettingsController {

    public record SettingsForm(@NotBlank @Size(max = 60) String appName, @NotBlank @Size(max = 120) String churchName,
                               @NotBlank @Size(max = 12) String churchAbbreviation,
                               @NotBlank @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Use a colour like #1D3461") String primaryColor,
                               @NotBlank @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Use a colour like #B8892F") String accentColor,
                               @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$", message = "Use a 3-letter currency code such as RWF") String currency,
                               Boolean emailNotifications, Boolean defaultRequiresApproval, Boolean mfaRequired) { }

    /** What the administrator sees: branding plus the two operating switches. */
    public record AdminSettings(String appName, String churchName, String churchAbbreviation, String primaryColor, String accentColor, String currency,
                                boolean emailNotifications, boolean defaultRequiresApproval, boolean mfaRequired) { }

    private final JdbcTemplate jdbc;
    private final SettingsService settings;
    private final AuditService audit;
    private final com.cfap.ministrytrack.auth.mfa.MfaService mfa;

    public SettingsController(JdbcTemplate jdbc, SettingsService settings, AuditService audit, com.cfap.ministrytrack.auth.mfa.MfaService mfa) {
        this.mfa = mfa;
        this.jdbc = jdbc;
        this.settings = settings;
        this.audit = audit;
    }

    @GetMapping
    public ApiResponse<AdminSettings> get() { return ApiResponse.ok(view()); }

    private AdminSettings view() {
        BrandingResponse b = settings.branding();
        return new AdminSettings(b.appName(), b.churchName(), b.churchAbbreviation(), b.primaryColor(), b.accentColor(), b.currency(),
                settings.flag("notifications.email_enabled", false), settings.flag("approval.default_requires_church_approval", true),
                settings.flag("security.mfa_required", false));
    }

    @PutMapping
    @Transactional
    public ApiResponse<AdminSettings> update(@Valid @RequestBody SettingsForm f) {
        StringBuilder changed = new StringBuilder();
        put("app.name", f.appName().trim(), changed);
        put("church.name", f.churchName().trim(), changed);
        put("church.abbreviation", f.churchAbbreviation().trim(), changed);
        put("branding.primary_color", f.primaryColor(), changed);
        put("branding.accent_color", f.accentColor(), changed);
        put("finance.currency", f.currency().toUpperCase(), changed);
        if (f.emailNotifications() != null) put("notifications.email_enabled", f.emailNotifications().toString(), changed);
        if (f.mfaRequired() != null) {
            // turning it on for everyone must not lock out the person doing it
            if (f.mfaRequired() && !mfa.isEnabled(com.cfap.ministrytrack.security.SecurityUtils.currentUserId().orElseThrow())) {
                throw new com.cfap.ministrytrack.common.exception.ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "ENROLL_FIRST",
                        "Turn on two-step sign-in for your own account first, then require it for everyone.");
            }
            put("security.mfa_required", f.mfaRequired().toString(), changed);
        }
        if (f.defaultRequiresApproval() != null) put("approval.default_requires_church_approval", f.defaultRequiresApproval().toString(), changed);
        if (!changed.isEmpty()) audit.record("SETTINGS_UPDATED", "SYSTEM_SETTING", "branding", changed.toString());
        return ApiResponse.ok(view());
    }

    private void put(String key, String value, StringBuilder changed) {
        int n = jdbc.update("update system_settings set setting_value = ?, updated_at = ? where setting_key = ? and setting_value is distinct from ?",
                value, Timestamp.from(Instant.now()), key, value);
        if (n > 0) changed.append(changed.isEmpty() ? "" : ", ").append(key);
    }
}
