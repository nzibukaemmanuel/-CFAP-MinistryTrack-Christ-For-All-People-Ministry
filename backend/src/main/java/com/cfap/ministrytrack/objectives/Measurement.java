package com.cfap.ministrytrack.objectives;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Append-only. A correction is a new row whose {@code supersedes} points at the row it replaces. */
@Entity
@Table(name = "indicator_measurements")
public class Measurement {
    public enum Rating { NOT_MET, PARTIALLY_MET, MET, EXCEEDED }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "indicator_id") private Indicator indicator;
    private LocalDate measuredOn;
    private BigDecimal actualValue;
    @Enumerated(EnumType.STRING) @Column(name = "qualitative_rating") private Rating rating;
    private String notes;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "activity_id") private Activity activity;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "supersedes_id") private Measurement supersedes;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "recorded_by") private User recordedBy;
    private Instant recordedAt = Instant.now();

    protected Measurement() { }

    public Measurement(Indicator indicator, LocalDate measuredOn, BigDecimal value, Rating rating, String notes, Activity activity,
                       Measurement supersedes, User by) {
        this.indicator = indicator; this.measuredOn = measuredOn; this.actualValue = value; this.rating = rating; this.notes = notes;
        this.activity = activity; this.supersedes = supersedes; this.recordedBy = by;
    }

    public UUID getId() { return id; }
    public Indicator getIndicator() { return indicator; }
    public LocalDate getMeasuredOn() { return measuredOn; }
    public BigDecimal getActualValue() { return actualValue; }
    public Rating getRating() { return rating; }
    public String getNotes() { return notes; }
    public Activity getActivity() { return activity; }
    public Measurement getSupersedes() { return supersedes; }
    public User getRecordedBy() { return recordedBy; }
    public Instant getRecordedAt() { return recordedAt; }
}
