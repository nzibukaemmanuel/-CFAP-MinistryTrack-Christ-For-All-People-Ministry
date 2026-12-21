package com.cfap.ministrytrack.members;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MinistryMemberRepository extends JpaRepository<MinistryMember, UUID> {
    Optional<MinistryMember> findByMinistryIdAndUserId(UUID ministryId, UUID userId);

    boolean existsByMinistryIdAndUserIdAndLeftOnIsNull(UUID ministryId, UUID userId);

    @Query("select m from MinistryMember m join fetch m.user u where m.ministry.id = :ministryId and (:includeFormer = true or m.leftOn is null)")
    Page<MinistryMember> findPage(UUID ministryId, boolean includeFormer, Pageable pageable);

    @Query("select m.ministry.id, count(m) from MinistryMember m where m.ministry.id in :ids and m.leftOn is null group by m.ministry.id")
    List<Object[]> countActiveByMinistry(Collection<UUID> ids);

    long countByMinistryIdAndLeftOnIsNull(UUID ministryId);
}
