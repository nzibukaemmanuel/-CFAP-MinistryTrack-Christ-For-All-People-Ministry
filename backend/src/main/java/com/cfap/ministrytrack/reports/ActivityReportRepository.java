package com.cfap.ministrytrack.reports;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface ActivityReportRepository extends JpaRepository<ActivityReport, UUID>, JpaSpecificationExecutor<ActivityReport> {
    List<ActivityReport> findByActivityIdOrderByVersionNoDesc(UUID activityId);

    Optional<ActivityReport> findFirstByActivityIdOrderByVersionNoDesc(UUID activityId);

    @Query("select r.status, count(r) from ActivityReport r where r.activity.ministry.id = :ministryId and r.status <> 'DRAFT' group by r.status")
    List<Object[]> countByStatusForMinistry(UUID ministryId);
}
