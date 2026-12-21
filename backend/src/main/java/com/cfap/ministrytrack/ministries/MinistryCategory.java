package com.cfap.ministrytrack.ministries;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "ministry_categories")
public class MinistryCategory {
    @Id private UUID id = UUID.randomUUID();
    private String name;
    private String description;
    private boolean active = true;

    protected MinistryCategory() { }

    public MinistryCategory(String name, String description) { this.name = name; this.description = description; }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public void setName(String n) { this.name = n; }
    public String getDescription() { return description; }
    public void setDescription(String d) { this.description = d; }
    public boolean isActive() { return active; }
    public void setActive(boolean a) { this.active = a; }
}
