-- The same as Discord's: one bot for everyone.
CREATE TABLE telegram_bot (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  -- Encrypted with a secret that is not in the database nor in its backups.
  token TEXT NOT NULL,
  app_id TEXT NOT NULL,
  bot_name TEXT NOT NULL
) STRICT;

-- Whom the bot answers, and about whose finances.
CREATE TABLE telegram_links (
  user_id TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  telegram_id TEXT UNIQUE,
  telegram_name TEXT,
  code TEXT UNIQUE,
  code_expires_at INTEGER,
  -- In the database of that person.
  conversation_id TEXT
) STRICT, WITHOUT ROWID;
