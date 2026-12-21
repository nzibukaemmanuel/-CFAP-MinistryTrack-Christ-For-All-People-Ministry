package com.cfap.ministrytrack.activities;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityTaskRepository extends JpaRepository<ActivityTask, UUID> {
    List<ActivityTask> findByActivityIdOrderByCreatedAtAsc(UUID activityId);
}
