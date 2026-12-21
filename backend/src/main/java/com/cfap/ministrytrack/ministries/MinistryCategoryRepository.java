package com.cfap.ministrytrack.ministries;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MinistryCategoryRepository extends JpaRepository<MinistryCategory, UUID> {
    List<MinistryCategory> findAllByOrderByNameAsc();
    boolean existsByNameIgnoreCase(String name);
}
