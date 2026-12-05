-- Star gifts (SPEC 5.5 BR-SG-1..7, DATA-MODEL 3.9): one row per gift, never changed or deleted (BR-SG-4).
CREATE TABLE star_gift (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    couple_id   BIGINT       NOT NULL,
    giver_id    BIGINT       NOT NULL,
    receiver_id BIGINT       NOT NULL,
    -- BR-SG-1: at least one star. The daily total (BR-SG-2) lives in daily_quota, not here.
    amount      INT          NOT NULL,
    -- BR-SG-1: required, at most limits.star-message characters, checked in Java after NFC (SPEC 6).
    message     VARCHAR(200) NOT NULL,
    created_at  DATETIME(6)  NOT NULL,
    CONSTRAINT pk_star_gift PRIMARY KEY (id),
    CONSTRAINT ck_star_gift_amount_positive CHECK (amount >= 1),
    -- BR-SG-1: always to the other person.
    CONSTRAINT ck_star_gift_giver_receiver CHECK (giver_id <> receiver_id),
    -- Foreign key indexes holding only that column (persistence.md).
    INDEX idx_star_gift_couple_id (couple_id),
    INDEX idx_star_gift_giver_id (giver_id),
    INDEX idx_star_gift_receiver_id (receiver_id),
    -- BR-SG-5 "Nhận được": couple_id = ? AND receiver_id = ? ORDER BY created_at DESC, id DESC (cursor-paged).
    INDEX idx_star_gift_couple_receiver_created (couple_id, receiver_id, created_at),
    -- BR-SG-7 "Đã tặng": couple_id = ? AND giver_id = ? ORDER BY created_at DESC, id DESC (cursor-paged).
    INDEX idx_star_gift_couple_giver_created (couple_id, giver_id, created_at),
    CONSTRAINT fk_star_gift_couple FOREIGN KEY (couple_id) REFERENCES couple (id),
    CONSTRAINT fk_star_gift_giver FOREIGN KEY (giver_id) REFERENCES users (id),
    CONSTRAINT fk_star_gift_receiver FOREIGN KEY (receiver_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
