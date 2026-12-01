package com.expensetracker.splittingservice.repository;

import com.expensetracker.splittingservice.entity.ExpenseGroup;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface GroupRepository extends JpaRepository<ExpenseGroup, UUID> {

    @Query("SELECT g FROM ExpenseGroup g WHERE g.id IN (SELECT gm.groupId FROM GroupMember gm WHERE gm.userId = :userId) ORDER BY g.createdAt DESC, g.id ASC")
    List<ExpenseGroup> findAllByUserId(@Param("userId") UUID userId);

    List<ExpenseGroup> findByCreatedByOrderByCreatedAtDesc(UUID createdBy);
}
