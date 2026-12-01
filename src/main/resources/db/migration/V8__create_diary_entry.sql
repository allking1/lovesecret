-- Diary entries (SPEC 4.3, 5.3 BR-DI-1..6, DATA-MODEL 3.6). No status column: an entry is EDITABLE while
-- now < created_at + diary.edit-window and PUBLISHED afterwards, derived on every request (BR-DI-3).
CREATE TABLE diary_entry (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    couple_id  BIGINT      NOT NULL,
    author_id  BIGINT      NOT NULL,
    -- At most limits.diary-content characters, checked in Java after NFC; TEXT holds 5,000 x 4 bytes.
    content    TEXT        NOT NULL,
    -- Start of the edit window, and the timeline order (BR-DI-6).
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_diary_entry PRIMARY KEY (id),
    -- One index per foreign key holding only that column, declared first so InnoDB picks it (persistence.md).
    INDEX idx_diary_entry_couple_id (couple_id),
    INDEX idx_diary_entry_author_id (author_id),
    -- Timeline, newest first, cursor-paged: couple_id = ? AND (created_at, id) < cursor ORDER BY created_at DESC, id DESC.
    INDEX idx_diary_entry_timeline (couple_id, created_at, id),
    CONSTRAINT fk_diary_entry_couple FOREIGN KEY (couple_id) REFERENCES couple (id),
    CONSTRAINT fk_diary_entry_author FOREIGN KEY (author_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
