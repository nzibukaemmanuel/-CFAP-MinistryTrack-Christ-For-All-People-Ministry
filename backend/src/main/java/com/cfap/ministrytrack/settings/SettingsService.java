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

    @Transactional(readOnly = true)
    public BrandingResponse branding() {
        Map<String, String> s = repository.findByPublicSettingTrue().stream()
                .filter(x -> x.getValue() != null)
                .collect(Collectors.toMap(SystemSetting::getKey, SystemSetting::getValue, (a, b) -> a));
        return new BrandingResponse(
                s.getOrDefault("app.name", "CFAP MinistryTrack"),
                s.getOrDefault("church.name", "Christ For All People Ministry"),
                s.getOrDefault("church.abbreviation", "CFAP"),
                s.getOrDefault("branding.primary_color", "#1E3A8A"),
                s.getOrDefault("branding.accent_color", "#B7791F"),
                s.getOrDefault("finance.currency", "RWF"));
    }
}
