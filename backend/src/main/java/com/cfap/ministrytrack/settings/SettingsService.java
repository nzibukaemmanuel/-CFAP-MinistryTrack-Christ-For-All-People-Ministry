package com.cfap.ministrytrack.settings;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SettingsService {

    private final SystemSettingRepository repository;

    public SettingsService(SystemSettingRepository repository) {
        this.repository = repository;
    }

    /** A boolean system setting; the fallback applies when the row is missing or not "true"/"false". */
    @Transactional(readOnly = true)
    public boolean flag(String key, boolean fallback) {
        return repository.findById(key).map(SystemSetting::getValue)
                .map(v -> "true".equalsIgnoreCase(v) ? Boolean.TRUE : "false".equalsIgnoreCase(v) ? Boolean.FALSE : null)
                .orElse(fallback);
    }

    @Transactional(readOnly = true)
    public BrandingResponse branding() {
        Map<String, String> s = repository.findByPublicSettingTrue().stream()
                .filter(x -> x.getValue() != null)
                .collect(Collectors.toMap(SystemSetting::getKey, SystemSetting::getValue, (a, b) -> a));
        return new BrandingResponse(
                s.getOrDefault("app.name", "CFAP MinistryTrack"),
                s.getOrDefault("church.name", "Christ For All People Ministry"),
                s.getOrDefault("church.abbreviation", "CFAP"),
                s.getOrDefault("branding.primary_color", "#1D3461"),
                s.getOrDefault("branding.accent_color", "#B8892F"),
                s.getOrDefault("finance.currency", "RWF"));
    }
}
