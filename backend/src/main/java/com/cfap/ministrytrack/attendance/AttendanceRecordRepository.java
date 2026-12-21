package com.cfap.ministrytrack.attendance;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, UUID> {
    @Query("select r from AttendanceRecord r left join fetch r.user where r.session.id = :sessionId order by r.participantName, r.id")
    List<AttendanceRecord> findForSession(UUID sessionId);

    @Query("select r.session.id, count(r) from AttendanceRecord r where r.session.id in :ids and r.present = true group by r.session.id")
    List<Object[]> presentCounts(Collection<UUID> ids);

    @Query("select r.user.id, count(r) from AttendanceRecord r where r.session.activity.ministry.id = :ministryId and r.session.voidedAt is null "
            + "and r.present = true and r.user is not null group by r.user.id order by count(r) desc")
    List<Object[]> attendedByMember(UUID ministryId);
}
