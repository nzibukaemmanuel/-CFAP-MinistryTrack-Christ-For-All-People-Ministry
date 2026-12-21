package com.cfap.ministrytrack.activities;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityProgressRepository extends JpaRepository<ActivityProgress, UUID> {
    List<ActivityProgress> findByActivityIdOrderByChangedAtDesc(UUID activityId);
}
