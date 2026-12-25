-- Payments, income and transfers that repeat.
CREATE TABLE schedules (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  kind TEXT NOT NULL CHECK (kind IN ('income','expense','transfer')),
  account_id TEXT NOT NULL REFERENCES accounts(id),
  to_account_id TEXT REFERENCES accounts(id),
  category_id TEXT REFERENCES categories(id),
  charges_gmf INTEGER NOT NULL DEFAULT 0 CHECK (charges_gmf IN (0,1)),
  subscription INTEGER NOT NULL DEFAULT 0 CHECK (subscription IN (0,1)),
  -- From this day on it is recorded without asking. Empty if it waits for confirmation.
  automatic_from TEXT,
  -- JSON, like the terms of a card.
  recurrence TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active','paused','cancelled')),
  -- Nothing falls from this day on while it is paused or cancelled.
  stopped_from TEXT,
  version INTEGER NOT NULL DEFAULT 1,
  created_at INTEGER NOT NULL,
  CHECK ((status = 'active') = (stopped_from IS NULL)),
  CHECK ((kind = 'transfer') = (to_account_id IS NOT NULL))
) STRICT;

-- Each price applies from its date on. What was already recorded keeps its own amount.
CREATE TABLE schedule_prices (
  schedule_id TEXT NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
  from_date TEXT NOT NULL,
  amount INTEGER NOT NULL CHECK (amount > 0),
  PRIMARY KEY (schedule_id, from_date)
) STRICT, WITHOUT ROWID;

-- The dates already resolved. The key is what prevents recording one twice.
CREATE TABLE schedule_occurrences (
  schedule_id TEXT NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
  date TEXT NOT NULL,
  -- `linked` is a transaction that already existed.
  status TEXT NOT NULL CHECK (status IN ('recorded','linked','skipped','paused')),
  -- Only undoing an import removes a transaction for good: then the date opens again.
  transaction_id TEXT UNIQUE REFERENCES transactions(id) ON DELETE CASCADE,
  created_at INTEGER NOT NULL,
  PRIMARY KEY (schedule_id, date),
  CHECK ((status IN ('recorded','linked')) = (transaction_id IS NOT NULL))
) STRICT, WITHOUT ROWID;
