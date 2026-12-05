-- Star wallets (SPEC 5.5 BR-SG-3, BR-SG-7, DATA-MODEL 3.8): one per person per couple.
-- Created by the first gift received (upsert in StarWalletRepository.credit), not when the couple forms: until then
-- the wallet reads as 0 stars. That keeps star out of the pairing transaction and needs no backfill for couples
-- formed before this migration (decision 05/12/2026).
CREATE TABLE star_wallet (
    id             BIGINT NOT NULL AUTO_INCREMENT,
    couple_id      BIGINT NOT NULL,
    user_id        BIGINT NOT NULL,
    -- Stars left to spend; slice 8 (opening a Secret) takes from it.
    balance        INT    NOT NULL DEFAULT 0,
    -- Every star ever received in this couple; only grows (BR-SG-3, BR-SG-4).
    total_received INT    NOT NULL DEFAULT 0,
    CONSTRAINT pk_star_wallet PRIMARY KEY (id),
    -- Last line of defence for slice 8: a spend that would go below zero fails here even if Java missed it.
    CONSTRAINT ck_star_wallet_balance_non_negative CHECK (balance >= 0),
    CONSTRAINT ck_star_wallet_total_received_non_negative CHECK (total_received >= 0),
    -- Foreign key indexes, declared before the UNIQUE so InnoDB picks them for the foreign keys (persistence.md).
    INDEX idx_star_wallet_couple_id (couple_id),
    INDEX idx_star_wallet_user_id (user_id),
    -- One wallet per person per couple: the key the upsert collides on, and the "my wallet" lookup (BR-SG-7).
    CONSTRAINT uk_star_wallet_couple_user UNIQUE (couple_id, user_id),
    CONSTRAINT fk_star_wallet_couple FOREIGN KEY (couple_id) REFERENCES couple (id),
    CONSTRAINT fk_star_wallet_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
