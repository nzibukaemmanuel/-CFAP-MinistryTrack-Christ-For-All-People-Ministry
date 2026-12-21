package com.cfap.ministrytrack.objectives;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "performance_indicators")
public class Indicator {
    public enum Type { COUNT, PERCENTAGE, AMOUNT, MILESTONE, QUALITATIVE }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "objective_id") private Objective objective;
    private String name;
    @Enumerated(EnumType.STRING) private Type measurementType;
    private String unit;
    private BigDecimal targetValue;
    private BigDecimal baselineValue = BigDecimal.ZERO;
    private boolean lowerIsBetter;
    private boolean active = true;
    @Column(updatable = false) private Instant createdAt = Instant.now();

    protected Indicator() { }

    public Indicator(Objective objective, String name, Type type) { this.objective = objective; this.name = name; this.measurementType = type; }

    public UUID getId() { return id; }
    public Objective getObjective() { return objective; }
    public String getName() { return name; }
    public void setName(String v) { name = v; }
    public Type getMeasurementType() { return measurementType; }
    public String getUnit() { return unit; }
    public void setUnit(String v) { unit = v; }
    public BigDecimal getTargetValue() { return targetValue; }
    public void setTargetValue(BigDecimal v) { targetValue = v; }
    public BigDecimal getBaselineValue() { return baselineValue; }
    public void setBaselineValue(BigDecimal v) { baselineValue = v; }
    public boolean isLowerIsBetter() { return lowerIsBetter; }
    public void setLowerIsBetter(boolean v) { lowerIsBetter = v; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { active = v; }
}
