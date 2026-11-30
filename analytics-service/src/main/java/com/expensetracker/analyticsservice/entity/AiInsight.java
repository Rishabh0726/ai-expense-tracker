package com.expensetracker.analyticsservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "ai_insights")
public class AiInsight {

    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "id", nullable = false, length = 36)
    private UUID id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "user_id", nullable = false, length = 36)
    private UUID userId;

    @Column(name = "month", nullable = false, length = 7)
    private String month;

    @Column(name = "insight_text", nullable = false, columnDefinition = "TEXT")
    private String insightText;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recommendations", nullable = false, columnDefinition = "JSON")
    private List<String> recommendations = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "summary_data", nullable = false, columnDefinition = "JSON")
    private String summaryData;

    @Column(name = "model", nullable = false, length = 100)
    private String model;

    @Column(name = "generated_at", nullable = false)
    private LocalDateTime generatedAt;

    protected AiInsight() {
    }

    public AiInsight(
            UUID id,
            UUID userId,
            String month,
            String insightText,
            List<String> recommendations,
            String summaryData,
            String model,
            LocalDateTime generatedAt) {
        this.id = id != null ? id : UUID.randomUUID();
        this.userId = Objects.requireNonNull(userId, "userId must not be null");
        this.month = Objects.requireNonNull(month, "month must not be null");
        this.insightText = Objects.requireNonNull(insightText, "insightText must not be null");
        this.recommendations = recommendations != null ? new ArrayList<>(recommendations) : new ArrayList<>();
        this.summaryData = Objects.requireNonNull(summaryData, "summaryData must not be null");
        this.model = Objects.requireNonNull(model, "model must not be null");
        this.generatedAt = Objects.requireNonNull(generatedAt, "generatedAt must not be null");
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getMonth() {
        return month;
    }

    public String getInsightText() {
        return insightText;
    }

    public List<String> getRecommendations() {
        return recommendations;
    }

    public String getSummaryData() {
        return summaryData;
    }

    public String getModel() {
        return model;
    }

    public LocalDateTime getGeneratedAt() {
        return generatedAt;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public void setMonth(String month) {
        this.month = month;
    }

    public void setInsightText(String insightText) {
        this.insightText = insightText;
    }

    public void setRecommendations(List<String> recommendations) {
        this.recommendations = recommendations != null ? new ArrayList<>(recommendations) : new ArrayList<>();
    }

    public void setSummaryData(String summaryData) {
        this.summaryData = summaryData;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public void setGeneratedAt(LocalDateTime generatedAt) {
        this.generatedAt = generatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AiInsight aiInsight = (AiInsight) o;
        return Objects.equals(id, aiInsight.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
