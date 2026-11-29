package com.expensetracker.expenseservice.repository;

import com.expensetracker.expenseservice.entity.Expense;
import com.expensetracker.expenseservice.entity.ExpenseCategory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExpenseRepository extends JpaRepository<Expense, UUID> {

    Page<Expense> findByUserIdOrderByExpenseDateDescCreatedAtDesc(UUID userId, Pageable pageable);

    Optional<Expense> findByIdAndUserId(UUID id, UUID userId);

    List<Expense> findByUserIdOrderByExpenseDateDescCreatedAtDesc(UUID userId);

    List<Expense> findByUserIdAndCategoryOrderByExpenseDateDescCreatedAtDesc(UUID userId, ExpenseCategory category);

    List<Expense> findByUserIdAndExpenseDateGreaterThanEqualAndExpenseDateLessThanOrderByExpenseDateDescCreatedAtDesc(
            UUID userId,
            LocalDate startInclusive,
            LocalDate endExclusive);

    @Query("""
            SELECT COALESCE(SUM(e.amount), 0)
            FROM Expense e
            WHERE e.userId = :userId
              AND e.category = :category
              AND e.expenseDate >= :startInclusive
              AND e.expenseDate < :endExclusive
            """)
    BigDecimal sumAmountByUserIdAndCategoryAndDateRange(
            @Param("userId") UUID userId,
            @Param("category") ExpenseCategory category,
            @Param("startInclusive") LocalDate startInclusive,
            @Param("endExclusive") LocalDate endExclusive);
}
