-- Money set aside for something. It stays in its accounts: here is only how much each goal takes.
CREATE TABLE goals (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  kind TEXT NOT NULL CHECK (kind IN ('saving','emergency')),
  currency TEXT NOT NULL CHECK (currency IN ('COP','USD','EUR')),
  target INTEGER NOT NULL CHECK (target > 0),
  -- Of an emergency fund: the months of expenses the target covers.
  months INTEGER CHECK (months BETWEEN 1 AND 60),
  deadline TEXT,
  closed_on TEXT,
  -- What it had when it ended.
  closed_amount INTEGER CHECK (closed_amount >= 0),
  -- What was bought, and whether closing the goal is what recorded it.
  transaction_id TEXT REFERENCES transactions(id) ON DELETE SET NULL,
  recorded INTEGER NOT NULL DEFAULT 0 CHECK (recorded IN (0,1)),
  version INTEGER NOT NULL DEFAULT 1,
  created_at INTEGER NOT NULL,
  CHECK ((kind = 'emergency') = (months IS NOT NULL)),
  CHECK ((closed_on IS NULL) = (closed_amount IS NULL))
) STRICT;
-- Two would split the same purpose.
CREATE UNIQUE INDEX goals_emergency ON goals (currency) WHERE kind = 'emergency' AND closed_on IS NULL;

CREATE TABLE goal_shares (
  goal_id TEXT NOT NULL REFERENCES goals(id) ON DELETE CASCADE,
  account_id TEXT NOT NULL REFERENCES accounts(id),
  -- One or the other: a fixed amount, or a percentage of what the account is worth.
  amount INTEGER CHECK (amount > 0),
  percent TEXT,
  PRIMARY KEY (goal_id, account_id),
  CHECK ((amount IS NULL) <> (percent IS NULL))
) STRICT, WITHOUT ROWID;
CREATE INDEX goal_shares_account ON goal_shares (account_id);

-- Each limit applies from its month on. Empty: from then on there is none.
CREATE TABLE budgets (
  category_id TEXT NOT NULL REFERENCES categories(id),
  currency TEXT NOT NULL CHECK (currency IN ('COP','USD','EUR')),
  month TEXT NOT NULL CHECK (month GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-01'),
  amount INTEGER CHECK (amount > 0),
  PRIMARY KEY (category_id, currency, month)
) STRICT, WITHOUT ROWID;

-- A loan is an account: its balance is what is owed, negative if the user owes it.
CREATE TABLE loans (
  account_id TEXT PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
  direction TEXT NOT NULL CHECK (direction IN ('lent','borrowed')),
  -- Effective annual, in percent, as exact text.
  annual TEXT,
  due TEXT
) STRICT, WITHOUT ROWID;

-- What Keel needs to undo a movement of a loan.
CREATE TABLE loan_movements (
  transaction_id TEXT PRIMARY KEY REFERENCES transactions(id) ON DELETE CASCADE,
  loan_id TEXT NOT NULL REFERENCES loans(account_id) ON DELETE CASCADE,
  -- The interest of a payment is a transaction of its own.
  interest_id TEXT UNIQUE REFERENCES transactions(id) ON DELETE SET NULL,
  -- What it was before becoming a transfer. Empty if it was recorded from the loan.
  was TEXT CHECK (was IN ('income','expense')),
  category_id TEXT REFERENCES categories(id) ON DELETE SET NULL
) STRICT, WITHOUT ROWID;
CREATE INDEX loan_movements_loan ON loan_movements (loan_id);

-- The interest goes wherever its payment goes: without it, the debt would be wrong.
CREATE TRIGGER loan_interest_follows AFTER UPDATE OF deleted_at ON transactions
WHEN OLD.deleted_at IS NOT NEW.deleted_at
BEGIN
  UPDATE transactions
  SET deleted_at = NEW.deleted_at, updated_at = NEW.updated_at, version = version + 1
  WHERE id = (SELECT interest_id FROM loan_movements WHERE transaction_id = NEW.id)
    AND deleted_at IS NOT NEW.deleted_at;
END;
CREATE TRIGGER loan_interest_leaves AFTER DELETE ON loan_movements
WHEN OLD.interest_id IS NOT NULL
BEGIN
  DELETE FROM transactions WHERE id = OLD.interest_id;
END;
