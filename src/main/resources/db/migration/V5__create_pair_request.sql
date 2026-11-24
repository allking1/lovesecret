-- Pair requests (SPEC 4.1, 5.1 BR-PR-1..14, DATA-MODEL 3.2). Linked to users, not to codes, so a code
-- change does not affect pending requests (BR-PC-2). No UNIQUE "one pending per sender": an overdue
-- request may still be PENDING here until the job runs; the guard is locking both users rows.
CREATE TABLE pair_request (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    sender_id   BIGINT      NOT NULL,
    receiver_id BIGINT      NOT NULL,
    status      VARCHAR(10) NOT NULL,
    -- Overdue (EXPIRED) once created_at + pair.request.ttl <= now, even before the job runs (BR-PR-8).
    created_at  DATETIME(6) NOT NULL,
    -- When the request left PENDING; the resend cooldown counts from a DECLINED one (BR-PR-12).
    resolved_at DATETIME(6) NULL,
    CONSTRAINT pk_pair_request PRIMARY KEY (id),
    CONSTRAINT fk_pair_request_sender FOREIGN KEY (sender_id) REFERENCES users (id),
    CONSTRAINT fk_pair_request_receiver FOREIGN KEY (receiver_id) REFERENCES users (id),
    CONSTRAINT ck_pair_request_distinct_users CHECK (sender_id <> receiver_id),
    CONSTRAINT ck_pair_request_status CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED', 'EXPIRED')),
    CONSTRAINT ck_pair_request_resolved CHECK ((status = 'PENDING') = (resolved_at IS NULL)),
    -- The two foreign keys get their own single-column indexes, declared first so InnoDB picks them.
    -- InnoDB re-checks a foreign key (shared lock on the users row) whenever an UPDATE changes any column
    -- of the index backing it. If that index were (sender_id, status, ...), every status change would
    -- lock users rows behind our back, in the opposite order to accepting (users first, then
    -- pair_request), and accept vs cancel/decline/expiry would deadlock (found by PairingConcurrencyTest).
    INDEX idx_pair_request_sender (sender_id),
    INDEX idx_pair_request_receiver (receiver_id),
    -- BR-PR-2 / BR-PR-3 checks and the cursor-paged lists (newest first) read these indexes directly.
    INDEX idx_pair_request_sender_status_created (sender_id, status, created_at, id),
    INDEX idx_pair_request_receiver_status_created (receiver_id, status, created_at, id),
    -- BR-PR-12: was this sender declined by this receiver recently?
    INDEX idx_pair_request_cooldown (sender_id, receiver_id, status, resolved_at),
    -- Expiry job: PENDING and created_at <= cutoff.
    INDEX idx_pair_request_status_created (status, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
