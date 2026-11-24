-- Couples (SPEC 4.2, 5.1 BR-PR-10, DATA-MODEL 3.3). The breakup columns are created now because the
-- CHECKs tie every status to its columns; adding the columns later would mean dropping the CHECKs.
CREATE TABLE couple (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    -- Stored with user1_id < user2_id: one way to store each pair, and the lock order (smaller id first).
    user1_id     BIGINT      NOT NULL,
    user2_id     BIGINT      NOT NULL,
    status       VARCHAR(10) NOT NULL,
    -- Day 1 of the couple (dayNumber counts from here in Asia/Ho_Chi_Minh).
    created_at   DATETIME(6) NOT NULL,
    -- Breakup (slice 10): restore window ends at paused_at + breakup.pause-duration (derived).
    paused_at    DATETIME(6) NULL,
    paused_by_id BIGINT      NULL,
    ended_at     DATETIME(6) NULL,
    CONSTRAINT pk_couple PRIMARY KEY (id),
    CONSTRAINT fk_couple_user1 FOREIGN KEY (user1_id) REFERENCES users (id),
    CONSTRAINT fk_couple_user2 FOREIGN KEY (user2_id) REFERENCES users (id),
    CONSTRAINT fk_couple_paused_by FOREIGN KEY (paused_by_id) REFERENCES users (id),
    CONSTRAINT ck_couple_user_order CHECK (user1_id < user2_id),
    CONSTRAINT ck_couple_status CHECK (status IN ('ACTIVE', 'PAUSED', 'ENDED')),
    CONSTRAINT ck_couple_active_columns CHECK (
        status <> 'ACTIVE' OR (paused_at IS NULL AND paused_by_id IS NULL AND ended_at IS NULL)),
    CONSTRAINT ck_couple_paused_columns CHECK (
        status <> 'PAUSED' OR (paused_at IS NOT NULL AND paused_by_id IS NOT NULL AND ended_at IS NULL)),
    CONSTRAINT ck_couple_ended_columns CHECK (status <> 'ENDED' OR ended_at IS NOT NULL),
    INDEX idx_couple_status_paused_at (status, paused_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
