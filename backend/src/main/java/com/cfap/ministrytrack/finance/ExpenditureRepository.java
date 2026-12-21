package com.cfap.ministrytrack.finance;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ExpenditureRepository extends JpaRepository<Expenditure, UUID> {
    @Query("select e from Expenditure e join fetch e.category join fetch e.recordedBy where e.activity.id = :activityId order by e.spentOn desc, e.recordedAt desc")
    List<Expenditure> findForActivity(UUID activityId);

    @Query("select coalesce(sum(e.amount), 0) from Expenditure e where e.budget.id = :budgetId and e.voidedAt is null")
    BigDecimal totalSpent(UUID budgetId);

    @Query("select e.activity.id, coalesce(sum(e.amount), 0) from Expenditure e where e.activity.ministry.id = :ministryId and e.voidedAt is null group by e.activity.id")
    List<Object[]> spentByActivity(UUID ministryId);
}
