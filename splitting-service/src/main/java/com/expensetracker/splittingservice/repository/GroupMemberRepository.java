package com.expensetracker.splittingservice.repository;

import com.expensetracker.splittingservice.entity.GroupMember;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface GroupMemberRepository extends JpaRepository<GroupMember, UUID> {

    List<GroupMember> findByGroupIdOrderByJoinedAtAsc(UUID groupId);

    boolean existsByGroupIdAndUserId(UUID groupId, UUID userId);

    Optional<GroupMember> findByGroupIdAndUserId(UUID groupId, UUID userId);

    long countByGroupId(UUID groupId);

    List<GroupMember> findByUserId(UUID userId);

    List<GroupMember> findByGroupIdAndUserIdIn(UUID groupId, Collection<UUID> userIds);
}
