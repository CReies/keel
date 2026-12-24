-- How it counts towards net worth. SQLite cannot extend the CHECK of `kind` without rebuilding the table.
ALTER TABLE accounts ADD COLUMN role TEXT NOT NULL DEFAULT 'available'
  CHECK (role IN ('available','card','investment'));

-- Only if the money reached that account on a day other than the transaction's.
ALTER TABLE entries ADD COLUMN date TEXT;

-- Confirmed by the bank. If the amount changes later, it stops being valid without touching this table.
CREATE TABLE verified (
  transaction_id TEXT NOT NULL REFERENCES transactions(id) ON DELETE CASCADE,
  account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  amount INTEGER NOT NULL,
  PRIMARY KEY (transaction_id, account_id)
) STRICT, WITHOUT ROWID;

-- The real balance accepted on a date. If the calculated one drifts, something earlier changed.
CREATE TABLE closings (
  account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  date TEXT NOT NULL,
  balance INTEGER NOT NULL,
  created_at INTEGER NOT NULL,
  PRIMARY KEY (account_id, date)
) STRICT, WITHOUT ROWID;

CREATE TABLE imports (
  id TEXT PRIMARY KEY,
  source TEXT NOT NULL CHECK (source IN ('actual','reading')),
  file TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  undone_at INTEGER
) STRICT;

-- What each import produced. Avoids duplicates when repeating it and allows undoing it.
CREATE TABLE imported (
  source TEXT NOT NULL,
  kind TEXT NOT NULL CHECK (kind IN ('account','category','transaction','closing','product')),
  key TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  import_id TEXT NOT NULL REFERENCES imports(id),
  effect TEXT NOT NULL CHECK (effect IN ('created','linked','verified','converted')),
  -- The kind a transaction had before becoming a transfer.
  detail TEXT,
  PRIMARY KEY (source, kind, key)
) STRICT, WITHOUT ROWID;
CREATE INDEX imported_import ON imported (import_id);
CREATE INDEX imported_entity ON imported (entity_id);

CREATE TABLE csv_templates (
  name TEXT PRIMARY KEY COLLATE NOCASE,
  headers TEXT NOT NULL,
  options TEXT NOT NULL
) STRICT, WITHOUT ROWID;
