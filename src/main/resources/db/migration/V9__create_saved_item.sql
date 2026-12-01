-- Saved items (SPEC 5.9 BR-SV-1..3, DATA-MODEL 3.12): a copy of a PUBLISHED diary entry (slice 5) or an
-- OPENED Secret (slice 8) of the partner. A copy, not a reference: it outlives the original and the couple.
CREATE TABLE saved_item (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    -- Lets slice 10 copy the couple's saved items into Archive and delete the rest on ENDED.
    couple_id   BIGINT       NOT NULL,
    -- Who saved it (the reader).
    owner_id    BIGINT       NOT NULL,
    -- SECRET is allowed already so slice 8 needs no migration.
    source_type VARCHAR(12)  NOT NULL,
    -- No foreign key: it points into one of two tables, and the original may be deleted (BR-SC-12).
    source_id   BIGINT       NOT NULL,
    -- Shown with the author's current display name (BR-SV-1).
    author_id   BIGINT       NOT NULL,
    -- Secrets only; limits.secret-title characters (diary entries have no title).
    title       VARCHAR(100) NULL,
    content     TEXT         NOT NULL,
    -- When the original was written.
    written_at  DATETIME(6)  NOT NULL,
    saved_at    DATETIME(6)  NOT NULL,
    CONSTRAINT pk_saved_item PRIMARY KEY (id),
    CONSTRAINT ck_saved_item_source_type CHECK (source_type IN ('DIARY_ENTRY', 'SECRET')),
    -- One index per foreign key holding only that column, declared first (persistence.md). Rows are never
    -- updated, so whichever index ends up backing fk_saved_item_owner cannot add hidden locks.
    INDEX idx_saved_item_owner_id (owner_id),
    INDEX idx_saved_item_couple_id (couple_id),
    INDEX idx_saved_item_author_id (author_id),
    -- BR-SV-2: each item saved once, also when two saves race. Doubles as the "did I save these?" lookup
    -- of the timeline and the "did the partner save this entry?" check of diary edit/withdraw.
    CONSTRAINT uk_saved_item_owner_source UNIQUE (owner_id, source_type, source_id),
    -- "Đã lưu" page, most recently saved first, cursor-paged:
    -- owner_id = ? AND couple_id = ? AND (saved_at, id) < cursor ORDER BY saved_at DESC, id DESC.
    INDEX idx_saved_item_list (owner_id, couple_id, saved_at, id),
    CONSTRAINT fk_saved_item_couple FOREIGN KEY (couple_id) REFERENCES couple (id),
    CONSTRAINT fk_saved_item_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    CONSTRAINT fk_saved_item_author FOREIGN KEY (author_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
