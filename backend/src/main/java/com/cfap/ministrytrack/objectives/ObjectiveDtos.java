package com.cfap.ministrytrack.objectives;

import com.cfap.ministrytrack.ministries.MinistryDtos.PersonRef;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ObjectiveDtos {
    private ObjectiveDtos() { }

    public record Ref(UUID id, String title) { }

    public record ObjectiveForm(@NotNull Objective.Scope scope, UUID ministryId, UUID parentId, @NotBlank @Size(max = 200) String title,
                                @Size(max = 4000) String description, @Size(max = 4000) String expectedOutcomes,
                                @NotNull LocalDate startDate, @NotNull LocalDate endDate, Objective.Status status) { }

    public record StatusRequest(@NotNull Objective.Status status) { }

    public record Summary(UUID id, String scope, UUID ministryId, String ministryName, Ref parent, String title, String status,
                          LocalDate startDate, LocalDate endDate, Double progressPercent, int indicatorCount, boolean canManage) { }

    public record MeasurementDto(UUID id, LocalDate measuredOn, BigDecimal value, String rating, String notes, UUID activityId,
                                 UUID supersedesId, boolean superseded, PersonRef by, Instant at) { }

    public record IndicatorDto(UUID id, String name, String type, String unit, BigDecimal target, BigDecimal baseline, boolean lowerIsBetter,
                               boolean active, Double progressPercent, MeasurementDto latest, List<MeasurementDto> measurements) { }

    public record Detail(Summary summary, String description, String expectedOutcomes, List<IndicatorDto> indicators, List<Ref> children) { }

    public record IndicatorForm(@NotBlank @Size(max = 200) String name, @NotNull Indicator.Type type, @Size(max = 40) String unit,
                                BigDecimal target, BigDecimal baseline, Boolean lowerIsBetter, Boolean active) { }

    public record MeasurementForm(@NotNull @PastOrPresent LocalDate measuredOn, BigDecimal value, Measurement.Rating rating,
                                  @Size(max = 2000) String notes, UUID activityId, UUID supersedesId) { }
}
