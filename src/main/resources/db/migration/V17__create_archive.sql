-- Archives left to each person when a couple ENDS (SPEC BR-BR-4…7, DATA-MODEL §3.13, §3.14).
-- A read-only copy, never a reference: the originals are deleted with the rest of the couple's data (BR-BR-5).

CREATE TABLE archive (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    owner_id   BIGINT      NOT NULL,
    -- The ENDED couple; its row is kept for ever (ENDED is final, SPEC 4.2).
    couple_id  BIGINT      NOT NULL,
    -- Shown with the current display name.
    partner_id BIGINT      NOT NULL,
    -- Copied from couple.created_at / couple.ended_at.
    started_at DATETIME(6) NOT NULL,
    ended_at   DATETIME(6) NOT NULL,
    CONSTRAINT pk_archive PRIMARY KEY (id),
    -- BR-BR-7, SPEC 7.3: one archive per person and ENDED couple, even if the ENDED scenario runs twice.
    CONSTRAINT uk_archive_couple_owner UNIQUE (couple_id, owner_id),
    -- One index per foreign key holding only that column, declared first so InnoDB picks it (persistence.md).
    INDEX idx_archive_couple_id (couple_id),
    INDEX idx_archive_owner_id (owner_id),
    INDEX idx_archive_partner_id (partner_id),
    -- The owner's archives, most recently ended first, cursor-paged:
    -- owner_id = :me AND (ended_at, id) < cursor ORDER BY ended_at DESC, id DESC.
    INDEX idx_archive_list (owner_id, ended_at, id),
    CONSTRAINT fk_archive_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    CONSTRAINT fk_archive_couple FOREIGN KEY (couple_id) REFERENCES couple (id),
    CONSTRAINT fk_archive_partner FOREIGN KEY (partner_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE archive_item (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    archive_id  BIGINT       NOT NULL,
    item_type   VARCHAR(12)  NOT NULL,
    -- OWN: written by the archive's owner; SAVED: the partner's writing the owner had saved (BR-BR-4).
    origin      VARCHAR(5)   NOT NULL,
    author_id   BIGINT       NOT NULL,
    -- Secrets only; limits.secret-title characters.
    title       VARCHAR(100) NULL,
    content     TEXT         NOT NULL,
    -- The state when the couple ended: a diary page never published stays a DRAFT, a Secret keeps its status.
    state       VARCHAR(10)  NOT NULL,
    -- When the original was written (BR-SC-11: for a Secret, when its author wrote it).
    written_at  DATETIME(6)  NOT NULL,
    CONSTRAINT pk_archive_item PRIMARY KEY (id),
    CONSTRAINT ck_archive_item_type CHECK (item_type IN ('DIARY_ENTRY', 'SECRET')),
    CONSTRAINT ck_archive_item_origin CHECK (origin IN ('OWN', 'SAVED')),
    CONSTRAINT ck_archive_item_state CHECK (
        (item_type = 'DIARY_ENTRY' AND state IN ('DRAFT', 'PUBLISHED'))
        OR (item_type = 'SECRET' AND state IN ('PRIVATE', 'SEALED', 'OPENED'))),
    INDEX idx_archive_item_archive_id (archive_id),
    INDEX idx_archive_item_author_id (author_id),
    -- One tab of an archive, oldest written first, cursor-paged:
    -- archive_id = ? AND item_type = ? AND (written_at, id) > cursor ORDER BY written_at, id.
    INDEX idx_archive_item_tab (archive_id, item_type, written_at, id),
    CONSTRAINT fk_archive_item_archive FOREIGN KEY (archive_id) REFERENCES archive (id),
    CONSTRAINT fk_archive_item_author FOREIGN KEY (author_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
