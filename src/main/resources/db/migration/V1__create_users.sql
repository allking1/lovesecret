-- Accounts (SPEC 5.1 BR-AC-1..5, DATA-MODEL 3.1).
-- accept_pair_requests and current_couple_id are added by the pairing slice, which uses them.
CREATE TABLE users (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    -- Trimmed + lower-cased in Java; binary collation so different e-mails never compare equal.
    email               VARCHAR(254) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    -- {bcrypt}... from DelegatingPasswordEncoder (68 chars); room left for another algorithm.
    password_hash       VARCHAR(100) NOT NULL,
    display_name        VARCHAR(50)  NOT NULL,
    -- Stored upper case without the dash, e.g. K7M2QX9P (BR-PC-1).
    pair_code           CHAR(8)      CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    failed_login_count  INT          NOT NULL DEFAULT 0,
    -- Locked while locked_until > now; derived at request time, no unlock job (BR-AC-5).
    locked_until        DATETIME(6)  NULL,
    -- Security stamp: bumped on password change; sessions carrying an older value are dropped.
    credentials_version INT          NOT NULL DEFAULT 0,
    created_at          DATETIME(6)  NOT NULL,
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT uk_users_pair_code UNIQUE (pair_code),
    -- 31 symbols: digits 2-9 and A-Z without I, L, O (BR-PC-1).
    CONSTRAINT ck_users_pair_code CHECK (pair_code REGEXP '^[2-9ABCDEFGHJKMNPQRSTUVWXYZ]{8}$'),
    CONSTRAINT ck_users_failed_login_count CHECK (failed_login_count >= 0),
    CONSTRAINT ck_users_credentials_version CHECK (credentials_version >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
