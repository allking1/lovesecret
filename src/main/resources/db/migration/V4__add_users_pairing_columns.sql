-- Pairing columns of users (SPEC BR-PR-1, BR-PR-13, DATA-MODEL 3.1).
ALTER TABLE users
    -- "Receive pair requests" switch, on by default (BR-PR-13).
    ADD COLUMN accept_pair_requests BOOLEAN NOT NULL DEFAULT TRUE AFTER pair_code,
    -- The ACTIVE/PAUSED couple. Assigned only by
    -- UPDATE ... WHERE id IN (:a, :b) AND current_couple_id IS NULL, which must touch exactly 2 rows:
    -- the guard that nobody ever belongs to two couples (BR-PR-1, SPEC 7.2).
    ADD COLUMN current_couple_id BIGINT NULL AFTER credentials_version,
    ADD CONSTRAINT fk_users_current_couple FOREIGN KEY (current_couple_id) REFERENCES couple (id);
