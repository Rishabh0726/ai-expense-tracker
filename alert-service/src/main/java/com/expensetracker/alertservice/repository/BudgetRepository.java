package com.expensetracker.alertservice.repository;

import com.expensetracker.alertservice.entity.Budget;
import com.expensetracker.alertservice.entity.ExpenseCategory;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface BudgetRepository extends JpaRepository<Budget, String> {

    Optional<Budget> findByUserIdAndCategoryAndMonth(String userId, ExpenseCategory category, String month);

    boolean existsByUserIdAndCategoryAndMonth(String userId, ExpenseCategory category, String month);

    List<Budget> findAllByUserIdOrderByCreatedAtDesc(String userId);

    List<Budget> findAllByUserIdOrderByCreatedAtDescIdDesc(String userId);

    List<Budget> findAllByUserIdAndMonthOrderByCreatedAtDesc(String userId, String month);

    List<Budget> findAllByUserIdAndMonthOrderByCreatedAtDescIdDesc(String userId, String month);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Budget b WHERE b.id = :id")
    Optional<Budget> findByIdForUpdate(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Budget b WHERE b.userId = :userId AND b.category = :category AND b.month = :month")
    Optional<Budget> findByUserIdAndCategoryAndMonthForUpdate(
            @Param("userId") String userId,
            @Param("category") ExpenseCategory category,
            @Param("month") String month);
}
