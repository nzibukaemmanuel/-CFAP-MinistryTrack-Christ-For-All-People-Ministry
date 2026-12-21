package com.cfap.ministrytrack.settings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "system_settings")
public class SystemSetting {

    @Id
    @Column(name = "setting_key", length = 100)
    private String key;

    @Column(name = "setting_value", length = 2000)
    private String value;

    @Column(length = 500)
    private String description;

    @Column(name = "public_setting", nullable = false)
    private boolean publicSetting;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected SystemSetting() { }

    public String getKey() { return key; }
    public String getValue() { return value; }
    public boolean isPublicSetting() { return publicSetting; }
}
