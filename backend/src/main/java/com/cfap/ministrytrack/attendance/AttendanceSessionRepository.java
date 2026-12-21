package com.cfap.ministrytrack.attendance;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AttendanceSessionRepository extends JpaRepository<AttendanceSession, UUID> {
    @Query("select s from AttendanceSession s join fetch s.recordedBy where s.activity.id = :activityId order by s.sessionDate desc, s.createdAt desc")
    List<AttendanceSession> findForActivity(UUID activityId);

    @Query("select s from AttendanceSession s join fetch s.activity a where a.ministry.id = :ministryId and s.voidedAt is null")
    List<AttendanceSession> findActiveForMinistry(UUID ministryId);
}
