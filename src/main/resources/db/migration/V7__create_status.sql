-- Status (SPEC 5.4, DATA-MODEL 3.7). One row per person: the primary key on user_id is BR-ST-3
-- ("no history") enforced by the database. Expiry is derived (set_at + status.ttl), no job deletes rows.
CREATE TABLE status (
    user_id   BIGINT      NOT NULL,
    -- Every read also filters on the caller's current couple, so a row left from an older couple never shows.
    couple_id BIGINT      NOT NULL,
    -- VARCHAR counts characters (code points), like status.max-length (SPEC 6).
    content   VARCHAR(60) NOT NULL,
    set_at    DATETIME(6) NOT NULL,
    CONSTRAINT pk_status PRIMARY KEY (user_id),
    INDEX idx_status_couple_id (couple_id),
    CONSTRAINT fk_status_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_status_couple FOREIGN KEY (couple_id) REFERENCES couple (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
