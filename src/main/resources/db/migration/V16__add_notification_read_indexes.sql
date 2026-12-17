-- Reading notifications (SPEC 5.8 BR-NT-5, slice 9, DATA-MODEL 3.15).

-- The bell page: one person's notifications, newest first, cursor (created_at, id) like every list.
CREATE INDEX idx_notification_user_created ON notification (user_id, created_at, id);

-- The unread count asked every notification.poll-interval (30 s): WHERE user_id = ? AND read_at IS NULL.
CREATE INDEX idx_notification_user_read ON notification (user_id, read_at);

-- No foreign key to users any more. Inserting a child row makes InnoDB take a shared lock on the parent row, so
-- notifying a third person in the middle of "accept" (BR-PR-10) would wait on that person's users row after the
-- pair_request rows are locked: the reverse of the pairing lock order (users, then pair_request), and two
-- acceptances at once could wait on each other in a cycle. user_id is always taken by the server from an existing
-- user, and accounts are never deleted (SPEC §9), so the constraint guarded nothing real.
ALTER TABLE notification DROP FOREIGN KEY fk_notification_user;

-- Only backed the foreign key; both indexes above start with user_id.
DROP INDEX idx_notification_user_id ON notification;
