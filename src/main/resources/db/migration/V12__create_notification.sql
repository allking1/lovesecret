-- In-app notifications (SPEC 5.8 BR-NT-1..5, DATA-MODEL 3.15). Created from slice 6 on (event reminders);
-- the list, the unread count and "mark as read" come in slice 9.
CREATE TABLE notification (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    -- BR-NT-4: belongs to the person, not the couple, and points at no source row, so it outlives both.
    user_id    BIGINT       NOT NULL,
    -- No CHECK: a new kind of notification only needs a new enum constant (DATA-MODEL 1).
    type       VARCHAR(40)  NOT NULL,
    -- The Vietnamese sentence, written once when the notification is created (BR-NT-4).
    content    VARCHAR(500) NOT NULL,
    created_at DATETIME(6)  NOT NULL,
    -- NULL = unread (BR-NT-5, slice 9).
    read_at    DATETIME(6)  NULL,
    CONSTRAINT pk_notification PRIMARY KEY (id),
    -- Foreign key index only. The list and unread-count indexes come with their queries in slice 9.
    INDEX idx_notification_user_id (user_id),
    CONSTRAINT fk_notification_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
