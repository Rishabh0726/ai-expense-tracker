package com.expensetracker.splittingservice.repository;

import com.expensetracker.splittingservice.entity.SharedExpense;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SharedExpenseRepository extends JpaRepository<SharedExpense, UUID> {

    List<SharedExpense> findByGroupIdOrderByExpenseDateDescCreatedAtDesc(UUID groupId);

    List<SharedExpense> findByGroupId(UUID groupId);

    Optional<SharedExpense> findByIdAndGroupId(UUID id, UUID groupId);

    List<SharedExpense> findByGroupIdAndPaidBy(UUID groupId, UUID paidBy);
}
