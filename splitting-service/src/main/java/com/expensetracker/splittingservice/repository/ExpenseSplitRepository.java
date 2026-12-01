package com.expensetracker.splittingservice.repository;

import com.expensetracker.splittingservice.entity.ExpenseSplit;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ExpenseSplitRepository extends JpaRepository<ExpenseSplit, UUID> {

    List<ExpenseSplit> findBySharedExpenseId(UUID sharedExpenseId);

    List<ExpenseSplit> findBySharedExpenseIdIn(Collection<UUID> sharedExpenseIds);

    @Query("SELECT es FROM ExpenseSplit es WHERE es.sharedExpenseId IN (SELECT se.id FROM SharedExpense se WHERE se.groupId = :groupId)")
    List<ExpenseSplit> findAllByGroupId(@Param("groupId") UUID groupId);

    boolean existsBySharedExpenseIdAndUserId(UUID sharedExpenseId, UUID userId);

    List<ExpenseSplit> findByUserId(UUID userId);
}
