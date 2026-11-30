CREATE TABLE IF NOT EXISTS ai_insights (
    id CHAR(36) NOT NULL,
    user_id CHAR(36) NOT NULL,
    month VARCHAR(7) NOT NULL,
    insight_text TEXT NOT NULL,
    recommendations JSON NOT NULL,
    summary_data JSON NOT NULL,
    model VARCHAR(100) NOT NULL,
    generated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_ai_insights PRIMARY KEY (id),
    INDEX idx_insights_user_generated (user_id, generated_at DESC, id DESC),
    INDEX idx_insights_user_month_generated (user_id, month, generated_at DESC, id DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
