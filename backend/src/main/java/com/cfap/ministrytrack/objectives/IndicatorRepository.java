package com.cfap.ministrytrack.objectives;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IndicatorRepository extends JpaRepository<Indicator, UUID> {
    List<Indicator> findByObjectiveIdOrderByCreatedAtAsc(UUID objectiveId);
    List<Indicator> findByObjectiveIdInOrderByCreatedAtAsc(Collection<UUID> objectiveIds);
}
