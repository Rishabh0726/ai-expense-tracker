package com.expensetracker.analyticsservice.repository;

import com.expensetracker.analyticsservice.entity.AiInsight;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AiInsightRepository extends JpaRepository<AiInsight, UUID> {

    Page<AiInsight> findByUserIdOrderByGeneratedAtDescIdDesc(UUID userId, Pageable pageable);

    Page<AiInsight> findByUserIdAndMonthOrderByGeneratedAtDescIdDesc(UUID userId, String month, Pageable pageable);

    List<AiInsight> findByUserIdOrderByGeneratedAtDescIdDesc(UUID userId);

    List<AiInsight> findByUserIdAndMonthOrderByGeneratedAtDescIdDesc(UUID userId, String month);

    Optional<AiInsight> findByIdAndUserId(UUID id, UUID userId);
}
