-- What is of the whole installation. The finances of each person are in a database of their own.
CREATE TABLE users (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL COLLATE NOCASE UNIQUE,
  -- The one who invites the others. There is only one, and its database is the first one Keel had.
  admin INTEGER NOT NULL CHECK (admin IN (0,1)),
  active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0,1)),
  -- Empty until the user creates it.
  password TEXT,
  -- Fingerprint of the code to create the password.
  code TEXT UNIQUE,
  -- Empty: it does not expire.
  code_expires_at INTEGER,
  created_at INTEGER NOT NULL
) STRICT;
CREATE UNIQUE INDEX users_admin ON users (admin) WHERE admin = 1;

CREATE TABLE sessions (
  fingerprint TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  created_at INTEGER NOT NULL,
  expires_at INTEGER NOT NULL,
  -- To the day.
  seen_at INTEGER NOT NULL,
  -- The name of the phone, if it is the app.
  device TEXT,
  -- What opened it, if it is a browser.
  browser TEXT
) STRICT, WITHOUT ROWID;
CREATE INDEX sessions_user ON sessions (user_id);

-- One row: the bot, for everyone.
CREATE TABLE discord_bot (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  -- Encrypted with a secret that is not in the database nor in its backups.
  token TEXT NOT NULL,
  app_id TEXT NOT NULL,
  bot_name TEXT NOT NULL
) STRICT;

-- Whom the bot answers, and about whose finances.
CREATE TABLE discord_links (
  user_id TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  discord_id TEXT UNIQUE,
  discord_name TEXT,
  code TEXT UNIQUE,
  code_expires_at INTEGER,
  -- In the database of that person.
  conversation_id TEXT
) STRICT, WITHOUT ROWID;
