-- Secrets (SPEC 4.4, 5.6 BR-SC-1..14, DATA-MODEL 3.11): PRIVATE -> SEALED (a price is set) -> OPENED (the partner
-- spent the stars); SEALED -> PRIVATE when withdrawn. Deleting removes the row in any state (BR-SC-12/13).
CREATE TABLE secret (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    couple_id  BIGINT       NOT NULL,
    author_id  BIGINT       NOT NULL,
    -- BR-SC-14: optional; a blank title is stored as NULL. At most limits.secret-title characters (Java, NFC).
    title      VARCHAR(100) NULL,
    -- At most limits.secret-content characters, checked in Java after NFC; TEXT holds 10,000 x 4 bytes.
    content    TEXT         NOT NULL,
    status     VARCHAR(10)  NOT NULL,
    -- Stars needed to open it while SEALED; the stars paid once OPENED. The ceiling (limits.secret-max-price) is
    -- configuration, so it is checked in Java, not here.
    price      INT          NULL,
    -- Written (the author's list order); last change by the author.
    created_at DATETIME(6)  NOT NULL,
    updated_at DATETIME(6)  NOT NULL,
    -- When the price was set (the partner's list order); a withdrawn Secret has none, sealing again sets a new one.
    sealed_at  DATETIME(6)  NULL,
    -- BR-SC-7: when the partner opened it.
    opened_at  DATETIME(6)  NULL,
    CONSTRAINT pk_secret PRIMARY KEY (id),
    CONSTRAINT ck_secret_status CHECK (status IN ('PRIVATE', 'SEALED', 'OPENED')),
    CONSTRAINT ck_secret_price_positive CHECK (price >= 1),
    -- BR-SC-2, BR-SC-5: a price exactly while SEALED or OPENED; withdrawing clears it.
    CONSTRAINT ck_secret_price_iff_sealed CHECK ((status = 'PRIVATE') = (price IS NULL)),
    CONSTRAINT ck_secret_sealed_at CHECK ((status = 'PRIVATE') = (sealed_at IS NULL)),
    -- BR-SC-7: the moment of opening exactly once OPENED.
    CONSTRAINT ck_secret_opened_at CHECK ((status = 'OPENED') = (opened_at IS NOT NULL)),
    -- One index per foreign key holding only that column, declared first so InnoDB picks it (persistence.md).
    INDEX idx_secret_couple_id (couple_id),
    INDEX idx_secret_author_id (author_id),
    -- The author's own list, newest written first, cursor-paged:
    -- couple_id = ? AND author_id = :me AND (created_at, id) < cursor ORDER BY created_at DESC, id DESC.
    INDEX idx_secret_own_list (couple_id, author_id, created_at, id),
    -- The partner's Secrets the caller may see (BR-SC-1/2), most recently sealed first, cursor-paged:
    -- couple_id = ? AND author_id = :partner AND sealed_at IS NOT NULL AND (sealed_at, id) < cursor.
    -- sealed_at IS NOT NULL stands for status IN ('SEALED', 'OPENED'), so status (changed by every
    -- transition) is in no index.
    INDEX idx_secret_partner_list (couple_id, author_id, sealed_at, id),
    CONSTRAINT fk_secret_couple FOREIGN KEY (couple_id) REFERENCES couple (id),
    CONSTRAINT fk_secret_author FOREIGN KEY (author_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
