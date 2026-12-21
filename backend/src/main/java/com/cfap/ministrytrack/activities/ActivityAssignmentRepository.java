package com.cfap.ministrytrack.activities;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ActivityAssignmentRepository extends JpaRepository<ActivityAssignment, UUID> {
    @Query("select a from ActivityAssignment a join fetch a.user where a.activity.id = :activityId and a.removedAt is null order by a.assignedAt")
    List<ActivityAssignment> findActive(UUID activityId);

    Optional<ActivityAssignment> findByActivityIdAndUserIdAndRole(UUID activityId, UUID userId, ActivityAssignment.Role role);

    boolean existsByActivityIdAndUserIdAndRoleAndRemovedAtIsNull(UUID activityId, UUID userId, ActivityAssignment.Role role);

    boolean existsByActivityIdAndUserIdAndRemovedAtIsNull(UUID activityId, UUID userId);
}
