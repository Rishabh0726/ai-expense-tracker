package com.expensetracker.alertservice.repository;

import com.expensetracker.alertservice.entity.Alert;
import com.expensetracker.alertservice.entity.AlertType;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AlertRepository extends JpaRepository<Alert, String> {

    List<Alert> findAllByUserIdOrderByTriggeredAtDesc(String userId);

    List<Alert> findAllByUserIdOrderByTriggeredAtDescIdDesc(String userId);

    List<Alert> findAllByUserIdAndIsReadOrderByTriggeredAtDesc(String userId, boolean isRead);

    List<Alert> findAllByUserIdAndIsReadOrderByTriggeredAtDescIdDesc(String userId, boolean isRead);

    Optional<Alert> findByIdAndUserId(String id, String userId);

    boolean existsByBudgetIdAndAlertType(String budgetId, AlertType alertType);

    @Query("SELECT a.alertType FROM Alert a WHERE a.budget.id = :budgetId")
    Set<AlertType> findAlertTypesByBudgetId(@Param("budgetId") String budgetId);
}
