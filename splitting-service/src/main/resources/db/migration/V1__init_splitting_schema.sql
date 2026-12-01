CREATE TABLE IF NOT EXISTS expense_groups (
    id CHAR(36) NOT NULL,
    name VARCHAR(100) NOT NULL,
    created_by CHAR(36) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_expense_groups PRIMARY KEY (id),
    INDEX idx_groups_created_by (created_by)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS group_members (
    id CHAR(36) NOT NULL,
    group_id CHAR(36) NOT NULL,
    user_id CHAR(36) NOT NULL,
    joined_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_group_members PRIMARY KEY (id),
    CONSTRAINT fk_group_members_group_id FOREIGN KEY (group_id) REFERENCES expense_groups (id) ON DELETE CASCADE,
    CONSTRAINT uk_group_members_group_user UNIQUE (group_id, user_id),
    INDEX idx_group_members_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS shared_expenses (
    id CHAR(36) NOT NULL,
    group_id CHAR(36) NOT NULL,
    paid_by CHAR(36) NOT NULL,
    title VARCHAR(200) NOT NULL,
    total_amount DECIMAL(12,2) NOT NULL,
    split_type VARCHAR(20) NOT NULL DEFAULT 'EQUAL',
    expense_date DATE NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_shared_expenses PRIMARY KEY (id),
    CONSTRAINT fk_shared_expenses_group_id FOREIGN KEY (group_id) REFERENCES expense_groups (id) ON DELETE CASCADE,
    CONSTRAINT chk_shared_expenses_total_amount CHECK (total_amount > 0),
    INDEX idx_shared_expenses_group_id (group_id),
    INDEX idx_shared_expenses_paid_by (paid_by)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS expense_splits (
    id CHAR(36) NOT NULL,
    shared_expense_id CHAR(36) NOT NULL,
    user_id CHAR(36) NOT NULL,
    amount_owed DECIMAL(12,2) NOT NULL,
    CONSTRAINT pk_expense_splits PRIMARY KEY (id),
    CONSTRAINT fk_expense_splits_shared_expense_id FOREIGN KEY (shared_expense_id) REFERENCES shared_expenses (id) ON DELETE CASCADE,
    CONSTRAINT chk_expense_splits_amount_owed CHECK (amount_owed >= 0),
    CONSTRAINT uk_splits_expense_user UNIQUE (shared_expense_id, user_id),
    INDEX idx_expense_splits_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
