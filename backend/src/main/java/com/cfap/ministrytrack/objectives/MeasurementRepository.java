package com.cfap.ministrytrack.objectives;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MeasurementRepository extends JpaRepository<Measurement, UUID> {
    @Query("select m from Measurement m join fetch m.recordedBy where m.indicator.id in :ids order by m.measuredOn desc, m.recordedAt desc")
    List<Measurement> findForIndicators(Collection<UUID> ids);

    boolean existsBySupersedesId(UUID id);
}
