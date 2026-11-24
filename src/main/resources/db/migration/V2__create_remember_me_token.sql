-- "Remember me" tokens (SPEC BR-AC-6, DATA-MODEL 3.16). The cookie holds series:token; only a
-- SHA-256 of the token is stored, so a leaked table cannot be used to sign in.
CREATE TABLE remember_me_token (
    id                  BIGINT      NOT NULL AUTO_INCREMENT,
    user_id             BIGINT      NOT NULL,
    -- 32 random bytes, base64url: identifies one browser for the whole life of the token.
    series              CHAR(43)    CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    token_hash          CHAR(64)    CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    -- Token replaced by the last rotation, accepted for a short grace period (two tabs at once).
    previous_token_hash CHAR(64)    CHARACTER SET ascii COLLATE ascii_bin NULL,
    rotated_at          DATETIME(6) NULL,
    expires_at          DATETIME(6) NOT NULL,
    created_at          DATETIME(6) NOT NULL,
    CONSTRAINT pk_remember_me_token PRIMARY KEY (id),
    CONSTRAINT uk_remember_me_token_series UNIQUE (series),
    CONSTRAINT fk_remember_me_token_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_remember_me_token_rotation CHECK ((previous_token_hash IS NULL) = (rotated_at IS NULL)),
    INDEX idx_remember_me_token_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
