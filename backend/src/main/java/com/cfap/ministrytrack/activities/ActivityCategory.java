package com.cfap.ministrytrack.activities;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "activity_categories")
public class ActivityCategory {
    @Id private UUID id = UUID.randomUUID();
    private String name;
    private String description;
    private boolean active = true;

    protected ActivityCategory() { }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public boolean isActive() { return active; }
}
