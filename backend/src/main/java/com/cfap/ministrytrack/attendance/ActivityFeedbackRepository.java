package com.cfap.ministrytrack.attendance;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ActivityFeedbackRepository extends JpaRepository<ActivityFeedback, UUID> {
    Optional<ActivityFeedback> findByActivityIdAndUserId(UUID activityId, UUID userId);

    List<ActivityFeedback> findByActivityIdOrderByCreatedAtDesc(UUID activityId);

    @Query("select avg(f.rating) from ActivityFeedback f where f.activity.ministry.id = :ministryId")
    Double averageForMinistry(UUID ministryId);
}
