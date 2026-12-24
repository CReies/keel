-- The name of the phone, if it is the app. Empty: a browser.
ALTER TABLE sessions ADD COLUMN device TEXT;
-- To the day: it is only written when the session is renewed.
ALTER TABLE sessions ADD COLUMN seen_at INTEGER;
