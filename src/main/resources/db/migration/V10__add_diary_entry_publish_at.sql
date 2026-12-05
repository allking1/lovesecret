-- Publish now and rewrite (SPEC 4.3, BR-DI-7, BR-DI-8, DATA-MODEL 3.6). The moment a page turns PUBLISHED is no
-- longer created_at + diary.edit-window: "Đăng ngay" brings it forward, "Viết lại" removes it (DRAFT), posting a
-- draft again sets a new one. So it is stored, and the state stays derived from it on every request:
--   DRAFT     <=> publish_at IS NULL
--   EDITABLE  <=> now < publish_at
--   PUBLISHED <=> publish_at <= now

-- The time a page was written: when it was written, or when it was posted again after a rewrite (BR-DI-8), which
-- is no longer "created". MySQL renames the column inside idx_diary_entry_timeline too, so the timeline keeps its
-- index: couple_id = ? ... ORDER BY written_at DESC, id DESC (BR-DI-6).
ALTER TABLE diary_entry RENAME COLUMN created_at TO written_at;

ALTER TABLE diary_entry ADD COLUMN publish_at DATETIME(6) NULL AFTER written_at;

-- Rows written before this migration: the window they were written under, 5 minutes (diary.edit-window default).
UPDATE diary_entry SET publish_at = written_at + INTERVAL 5 MINUTE;
