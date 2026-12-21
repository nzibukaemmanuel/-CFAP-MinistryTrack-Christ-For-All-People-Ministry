package com.cfap.ministrytrack.activities;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityApprovalRepository extends JpaRepository<ActivityApproval, UUID> {
    List<ActivityApproval> findByActivityIdOrderByDecidedAtDesc(UUID activityId);
}
