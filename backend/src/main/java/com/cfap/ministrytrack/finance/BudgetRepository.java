package com.cfap.ministrytrack.finance;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface BudgetRepository extends JpaRepository<Budget, UUID> {
    List<Budget> findByActivityIdOrderByCreatedAtDesc(UUID activityId);

    boolean existsByActivityIdAndStatusIn(UUID activityId, Collection<Budget.Status> statuses);

    Optional<Budget> findFirstByActivityIdAndStatus(UUID activityId, Budget.Status status);

    @Query(value = "select b from Budget b join fetch b.activity a join fetch a.ministry where (:status is null or b.status = :status)",
           countQuery = "select count(b) from Budget b where (:status is null or b.status = :status)")
    Page<Budget> queue(Budget.Status status, Pageable pageable);

    @Query("select b from Budget b join fetch b.activity a where a.ministry.id = :ministryId and b.status = com.cfap.ministrytrack.finance.Budget.Status.APPROVED")
    List<Budget> approvedForMinistry(UUID ministryId);
}
