package com.cfap.ministrytrack.objectives;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.OptionalDouble;

/** Pure progress arithmetic for indicators and objectives (0-100, never invented: no measurement means no progress figure). */
public final class IndicatorProgress {
    private IndicatorProgress() { }

    /** Progress of one indicator from its latest effective measurement, or null when it has none / cannot be computed. */
    public static Double of(Indicator i, Measurement latest) {
        if (latest == null) return null;
        if (i.getMeasurementType() == Indicator.Type.QUALITATIVE) {
            if (latest.getRating() == null) return null;
            return switch (latest.getRating()) { case NOT_MET -> 0.0; case PARTIALLY_MET -> 50.0; case MET, EXCEEDED -> 100.0; };
        }
        if (latest.getActualValue() == null || i.getTargetValue() == null) return null;
        BigDecimal span = i.getTargetValue().subtract(i.getBaselineValue());
        if (span.signum() == 0) return null;
        // the same formula serves "higher is better" (target > baseline) and "lower is better" (target < baseline)
        BigDecimal pct = latest.getActualValue().subtract(i.getBaselineValue()).multiply(BigDecimal.valueOf(100)).divide(span, 2, RoundingMode.HALF_UP);
        return Math.max(0.0, Math.min(100.0, pct.doubleValue()));
    }

    /** Average of the indicator progress values that exist; null when none do. */
    public static Double average(List<Double> values) {
        OptionalDouble avg = values.stream().filter(v -> v != null).mapToDouble(Double::doubleValue).average();
        return avg.isPresent() ? Math.round(avg.getAsDouble() * 10.0) / 10.0 : null;
    }
}
