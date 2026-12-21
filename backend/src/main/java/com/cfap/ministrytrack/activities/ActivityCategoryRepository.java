package com.cfap.ministrytrack.activities;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityCategoryRepository extends JpaRepository<ActivityCategory, UUID> {
    List<ActivityCategory> findAllByOrderByNameAsc();
}
