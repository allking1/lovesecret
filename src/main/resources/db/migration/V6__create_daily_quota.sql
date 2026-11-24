-- Per-day counters shared by the three daily limits (SPEC BR-PR-6, BR-PC-3, BR-SG-2; DATA-MODEL 3.10).
-- Only the mechanism lives here; each limit is passed in by its caller from configuration.
CREATE TABLE daily_quota (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    user_id    BIGINT      NOT NULL,
    quota_type VARCHAR(20) NOT NULL,
    -- Calendar day in Asia/Ho_Chi_Minh.
    quota_date DATE        NOT NULL,
    used       INT         NOT NULL DEFAULT 0,
    CONSTRAINT pk_daily_quota PRIMARY KEY (id),
    -- Target of INSERT ... ON DUPLICATE KEY UPDATE: at most one counter per user, type and day.
    CONSTRAINT uk_daily_quota_user_type_date UNIQUE (user_id, quota_type, quota_date),
    CONSTRAINT fk_daily_quota_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_daily_quota_type CHECK (quota_type IN ('PAIR_REQUEST', 'PAIR_CODE_CHANGE', 'STAR_GIFT')),
    CONSTRAINT ck_daily_quota_used CHECK (used >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
