-- The assistant only proposes: what it helped to record keeps the mark.
ALTER TABLE transactions ADD COLUMN assistant INTEGER NOT NULL DEFAULT 0 CHECK (assistant IN (0,1));

-- One row: how this person uses the assistant. Money in millionths of a dollar.
CREATE TABLE assistant (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  provider TEXT NOT NULL CHECK (provider IN ('openai','anthropic','compatible')),
  url TEXT NOT NULL,
  model TEXT NOT NULL,
  -- Encrypted with a secret that is not in the database nor in its backups.
  key TEXT,
  reads_images INTEGER NOT NULL CHECK (reads_images IN (0,1)),
  -- Per million tokens.
  input_price INTEGER NOT NULL CHECK (input_price >= 0),
  cached_price INTEGER NOT NULL CHECK (cached_price >= 0),
  output_price INTEGER NOT NULL CHECK (output_price >= 0),
  -- Empty: it does not listen to audio.
  voice_url TEXT,
  voice_model TEXT,
  -- Empty: the same as the model's.
  voice_key TEXT,
  -- Per minute.
  voice_price INTEGER NOT NULL DEFAULT 0 CHECK (voice_price >= 0),
  monthly_limit INTEGER NOT NULL CHECK (monthly_limit >= 0),
  -- The month in which the user chose to go past the limit.
  unlocked_month TEXT,
  -- Empty: the conversations are kept forever.
  keep_days INTEGER CHECK (keep_days BETWEEN 1 AND 3650),
  -- When the user accepted that what they write goes out to the provider.
  accepted_at INTEGER NOT NULL
) STRICT;

CREATE TABLE conversations (
  id TEXT PRIMARY KEY,
  title TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
) STRICT;
CREATE INDEX conversations_recent ON conversations (updated_at DESC, id DESC);

CREATE TABLE messages (
  seq INTEGER PRIMARY KEY,
  -- Of the device: sending it again does not repeat it.
  id TEXT NOT NULL UNIQUE,
  conversation_id TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
  role TEXT NOT NULL CHECK (role IN ('user','assistant')),
  text TEXT NOT NULL,
  -- What it came with. The photo and the audio are not kept.
  attachment TEXT CHECK (attachment IN ('photo','voice')),
  status TEXT NOT NULL CHECK (status IN ('pending','done','failed')),
  -- The error code, as the API answers it.
  error TEXT,
  created_at INTEGER NOT NULL
) STRICT;
CREATE INDEX messages_conversation ON messages (conversation_id, seq);

-- What the assistant understood. It becomes a transaction, with the same identifier, only when confirmed.
CREATE TABLE proposals (
  id TEXT PRIMARY KEY,
  message_id TEXT NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
  -- How the model names it in its conversation.
  number INTEGER NOT NULL,
  data TEXT NOT NULL,
  status TEXT NOT NULL CHECK (status IN ('open','confirmed','cancelled','replaced')),
  expires_at INTEGER NOT NULL
) STRICT;
CREATE INDEX proposals_message ON proposals (message_id);

-- What it did and what it cost, without what was said.
CREATE TABLE assistant_usage (
  id INTEGER PRIMARY KEY,
  at INTEGER NOT NULL,
  month TEXT NOT NULL,
  action TEXT NOT NULL,
  model TEXT NOT NULL,
  input_tokens INTEGER NOT NULL DEFAULT 0,
  cached_tokens INTEGER NOT NULL DEFAULT 0,
  output_tokens INTEGER NOT NULL DEFAULT 0,
  seconds INTEGER NOT NULL DEFAULT 0,
  cost INTEGER NOT NULL
) STRICT;
CREATE INDEX assistant_usage_month ON assistant_usage (month);

-- One row: the bot and the only person it answers.
CREATE TABLE discord (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  token TEXT NOT NULL,
  -- To know when the token is another one without reading it.
  version INTEGER NOT NULL DEFAULT 1,
  user_id TEXT,
  user_name TEXT,
  code TEXT,
  code_expires_at INTEGER,
  conversation_id TEXT REFERENCES conversations(id) ON DELETE SET NULL
) STRICT;
