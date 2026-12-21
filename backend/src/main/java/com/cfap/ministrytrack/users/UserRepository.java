package com.cfap.ministrytrack.users;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {
    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);

    @Query("select count(u) from User u join u.roles r where r.code = :roleCode and u.enabled = true")
    long countEnabledWithRole(String roleCode);

    @Query("select u from User u where u.enabled = true and (lower(u.email) like :q or lower(u.firstName) like :q or lower(u.lastName) like :q) "
            + "and u.id not in (select m.user.id from MinistryMember m where m.ministry.id = :ministryId and m.leftOn is null)")
    List<User> findMemberCandidates(UUID ministryId, String q, Pageable pageable);

    @Query("select distinct u from User u join u.roles r where u.enabled = true and r.code = 'MINISTRY_LEADER' "
            + "and (lower(u.email) like :q or lower(u.firstName) like :q or lower(u.lastName) like :q)")
    List<User> findLeaderCandidates(String q, Pageable pageable);
}
