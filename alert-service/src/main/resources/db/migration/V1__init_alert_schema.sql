-- V1__init_alert_schema.sql
-- Alert Service schema: budgets and alerts tables

CREATE TABLE IF NOT EXISTS budgets (
    id CHAR(36) NOT NULL,
    user_id CHAR(36) NOT NULL,
    category VARCHAR(50) NOT NULL,
    monthly_limit DECIMAL(12, 2) NOT NULL,
    month VARCHAR(7) NOT NULL,
    last_evaluated_total DECIMAL(16, 2) NOT NULL DEFAULT 0.00,
    last_evaluated_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_budgets_user_category_month UNIQUE (user_id, category, month),
    CONSTRAINT chk_budgets_monthly_limit CHECK (monthly_limit > 0),
    CONSTRAINT chk_budgets_last_evaluated_total CHECK (last_evaluated_total >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_budgets_user_id ON budgets (user_id);
CREATE INDEX idx_budgets_user_month ON budgets (user_id, month);

CREATE TABLE IF NOT EXISTS alerts (
    id CHAR(36) NOT NULL,
    user_id CHAR(36) NOT NULL,
    budget_id CHAR(36) NOT NULL,
    message VARCHAR(500) NOT NULL,
    alert_type VARCHAR(20) NOT NULL,
    triggered_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id),
    CONSTRAINT fk_alerts_budget_id FOREIGN KEY (budget_id) REFERENCES budgets (id) ON DELETE CASCADE,
    CONSTRAINT uk_alerts_budget_type UNIQUE (budget_id, alert_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_alerts_user_id ON alerts (user_id);
CREATE INDEX idx_alerts_user_read ON alerts (user_id, is_read);
