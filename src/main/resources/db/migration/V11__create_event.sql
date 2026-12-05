-- Events (SPEC 5.2 BR-EV-1..10, DATA-MODEL 3.4): each belongs to one person and only that person sees it.
-- Milestones are not stored: they are computed from origin_date, count_type and today (BR-EV-3/4/5).
CREATE TABLE event (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    -- Lets slice 10 delete the couple's events on ENDED (BR-BR-5); people without a couple have no events.
    couple_id   BIGINT       NOT NULL,
    -- BR-EV-1: every query filters on owner_id = the caller.
    owner_id    BIGINT       NOT NULL,
    -- At most limits.event-name characters, checked in Java after NFC (SPEC 6).
    name        VARCHAR(100) NOT NULL,
    origin_date DATE         NOT NULL,
    count_type  VARCHAR(8)   NOT NULL,
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    CONSTRAINT pk_event PRIMARY KEY (id),
    CONSTRAINT ck_event_count_type CHECK (count_type IN ('DAY', 'MONTH', 'YEAR', 'BIRTHDAY')),
    -- BR-EV-8 lower bound. The upper bound ("today") depends on the Clock, so Java checks it.
    CONSTRAINT ck_event_origin_date CHECK (origin_date >= '1900-01-01'),
    -- One index per foreign key holding only that column (persistence.md). idx_event_owner_id also serves the
    -- list (owner_id = ? AND couple_id = ?, at most limits.events-per-user rows per person) and the BR-EV-8 count.
    INDEX idx_event_owner_id (owner_id),
    -- Foreign key; deleting a couple's events on ENDED (slice 10).
    INDEX idx_event_couple_id (couple_id),
    CONSTRAINT fk_event_couple FOREIGN KEY (couple_id) REFERENCES couple (id),
    CONSTRAINT fk_event_owner FOREIGN KEY (owner_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Reminders already sent (BR-EV-7, BR-EV-9, DATA-MODEL 3.5): one row per (event, milestone, days before).
CREATE TABLE event_reminder (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    -- Side data of the event: deleted with it (the only ON DELETE CASCADE of the schema, DATA-MODEL 1).
    event_id       BIGINT      NOT NULL,
    milestone_date DATE        NOT NULL,
    -- One of event.reminder-days-before (3 or 1).
    days_before    TINYINT     NOT NULL,
    created_at     DATETIME(6) NOT NULL,
    CONSTRAINT pk_event_reminder PRIMARY KEY (id),
    CONSTRAINT ck_event_reminder_days_before CHECK (days_before > 0),
    -- Foreign key index, declared first so InnoDB picks it (persistence.md). Rows are never updated.
    INDEX idx_event_reminder_event_id (event_id),
    -- BR-EV-9: each reminder sent once, also when the job runs twice; doubles as the "already sent?" lookup.
    CONSTRAINT uk_event_reminder_event_milestone_days UNIQUE (event_id, milestone_date, days_before),
    CONSTRAINT fk_event_reminder_event FOREIGN KEY (event_id) REFERENCES event (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
