package com.cfap.ministrytrack.outreach;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OutreachRepository extends JpaRepository<OutreachRecord, UUID> {
    @Query(value = "select r from OutreachRecord r join fetch r.submittedBy left join fetch r.activity where r.ministry.id = :ministryId and (:type is null or r.recordType = :type)",
            countQuery = "select count(r) from OutreachRecord r where r.ministry.id = :ministryId and (:type is null or r.recordType = :type)")
    Page<OutreachRecord> findForMinistry(UUID ministryId, OutreachRecord.Type type, Pageable pageable);

    @Query("select r.recordType, r.indicator, coalesce(sum(r.quantity), 0), count(r) from OutreachRecord r where r.ministry.id = :ministryId and r.voidedAt is null "
            + "and r.periodStart >= :from and r.periodEnd <= :to group by r.recordType, r.indicator order by r.recordType, r.indicator")
    List<Object[]> totalsForMinistry(UUID ministryId, LocalDate from, LocalDate to);

    @Query("select r.recordType, r.indicator, coalesce(sum(r.quantity), 0), count(r) from OutreachRecord r where r.voidedAt is null "
            + "and r.periodStart >= :from and r.periodEnd <= :to group by r.recordType, r.indicator order by r.recordType, r.indicator")
    List<Object[]> totalsChurch(LocalDate from, LocalDate to);

    @Query("select r.ministry.id, r.ministry.name, r.indicator, coalesce(sum(r.quantity), 0) from OutreachRecord r where r.voidedAt is null "
            + "and r.periodStart >= :from and r.periodEnd <= :to and r.quantity is not null group by r.ministry.id, r.ministry.name, r.indicator order by r.ministry.name")
    List<Object[]> totalsByMinistry(LocalDate from, LocalDate to);
}
