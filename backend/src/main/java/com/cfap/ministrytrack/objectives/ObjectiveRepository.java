package com.cfap.ministrytrack.objectives;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ObjectiveRepository extends JpaRepository<Objective, UUID>, JpaSpecificationExecutor<Objective> {
    long countByParentId(UUID parentId);
}
