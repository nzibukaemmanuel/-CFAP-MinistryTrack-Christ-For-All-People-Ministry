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
                               @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$", message = "Use a 3-letter currency code such as RWF") String currency) { }

    private final JdbcTemplate jdbc;
    private final SettingsService settings;
    private final AuditService audit;

    public SettingsController(JdbcTemplate jdbc, SettingsService settings, AuditService audit) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.audit = audit;
    }

    @GetMapping
    public ApiResponse<BrandingResponse> get() { return ApiResponse.ok(settings.branding()); }

    @PutMapping
    @Transactional
    public ApiResponse<BrandingResponse> update(@Valid @RequestBody SettingsForm f) {
        StringBuilder changed = new StringBuilder();
        put("app.name", f.appName().trim(), changed);
        put("church.name", f.churchName().trim(), changed);
        put("church.abbreviation", f.churchAbbreviation().trim(), changed);
        put("branding.primary_color", f.primaryColor(), changed);
        put("branding.accent_color", f.accentColor(), changed);
        put("finance.currency", f.currency().toUpperCase(), changed);
        if (!changed.isEmpty()) audit.record("SETTINGS_UPDATED", "SYSTEM_SETTING", "branding", changed.toString());
        return ApiResponse.ok(settings.branding());
    }

    private void put(String key, String value, StringBuilder changed) {
        int n = jdbc.update("update system_settings set setting_value = ?, updated_at = ? where setting_key = ? and setting_value is distinct from ?",
                value, Timestamp.from(Instant.now()), key, value);
        if (n > 0) changed.append(changed.isEmpty() ? "" : ", ").append(key);
    }
}
