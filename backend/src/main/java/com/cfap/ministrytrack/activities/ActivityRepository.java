package com.cfap.ministrytrack.activities;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface ActivityRepository extends JpaRepository<Activity, UUID>, JpaSpecificationExecutor<Activity> {
    /** Other live activities that overlap in time and share the location or the owner. */
    @Query("""
            select a from Activity a join fetch a.ministry
            where a.id <> :id and a.status in :statuses and a.startAt < :endAt and a.endAt > :startAt
              and ((:location <> '' and lower(a.location) = lower(:location)) or a.owner.id = :ownerId)
            order by a.startAt""")
    List<Activity> findOverlapping(UUID id, Collection<Activity.Status> statuses, Instant startAt, Instant endAt, String location, UUID ownerId);
}
