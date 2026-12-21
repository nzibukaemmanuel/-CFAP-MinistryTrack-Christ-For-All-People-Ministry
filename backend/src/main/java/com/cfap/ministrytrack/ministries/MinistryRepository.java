package com.cfap.ministrytrack.ministries;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface MinistryRepository extends JpaRepository<Ministry, UUID>, JpaSpecificationExecutor<Ministry> {
    boolean existsByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);
}
