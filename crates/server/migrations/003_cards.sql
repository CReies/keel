-- How each card works. The terms are JSON: they change from one bank to another.
CREATE TABLE cards (
  account_id TEXT PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
  credit_limit INTEGER NOT NULL CHECK (credit_limit >= 0),
  -- Never the whole number.
  last4 TEXT NOT NULL DEFAULT '' CHECK (last4 = '' OR last4 GLOB '[0-9][0-9][0-9][0-9]'),
  terms TEXT NOT NULL,
  -- Set up from a statement. It is forgotten once the user edits it.
  import_id TEXT REFERENCES imports(id),
  version INTEGER NOT NULL DEFAULT 1
) STRICT;

CREATE TABLE card_rates (
  account_id TEXT NOT NULL REFERENCES cards(account_id) ON DELETE CASCADE,
  kind TEXT NOT NULL CHECK (kind IN ('purchase','advance','late')),
  from_date TEXT NOT NULL,
  -- Effective annual, in percent, as exact text.
  annual TEXT NOT NULL,
  PRIMARY KEY (account_id, kind, from_date)
) STRICT, WITHOUT ROWID;

-- What a transaction means for the card. Without a row, it follows from its kind and sign.
CREATE TABLE card_details (
  transaction_id TEXT PRIMARY KEY REFERENCES transactions(id) ON DELETE CASCADE,
  nature TEXT NOT NULL CHECK (nature IN
    ('purchase','advance','fee','interest','late_interest','payment','refund')),
  installments INTEGER NOT NULL DEFAULT 1 CHECK (installments BETWEEN 1 AND 120),
  with_interest INTEGER NOT NULL DEFAULT 0 CHECK (with_interest IN (0,1)),
  annual_rate TEXT,
  -- The purchase a payment or refund goes to.
  target_id TEXT REFERENCES transactions(id) ON DELETE SET NULL,
  import_id TEXT REFERENCES imports(id)
) STRICT, WITHOUT ROWID;
CREATE INDEX card_details_target ON card_details (target_id);
CREATE INDEX card_details_import ON card_details (import_id);

-- Real statements. Their values rule over the calculated ones.
CREATE TABLE card_statements (
  account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  cutoff TEXT NOT NULL,
  from_date TEXT,
  due TEXT NOT NULL,
  minimum INTEGER NOT NULL,
  total INTEGER NOT NULL,
  alternative INTEGER,
  interest INTEGER NOT NULL DEFAULT 0,
  late_interest INTEGER NOT NULL DEFAULT 0,
  -- Empty if it was typed by hand.
  import_id TEXT REFERENCES imports(id),
  PRIMARY KEY (account_id, cutoff)
) STRICT, WITHOUT ROWID;
CREATE INDEX card_statements_import ON card_statements (import_id);

CREATE TABLE card_lines (
  account_id TEXT NOT NULL,
  cutoff TEXT NOT NULL,
  position INTEGER NOT NULL,
  transaction_id TEXT REFERENCES transactions(id) ON DELETE SET NULL,
  line TEXT NOT NULL,
  PRIMARY KEY (account_id, cutoff, position),
  FOREIGN KEY (account_id, cutoff) REFERENCES card_statements(account_id, cutoff) ON DELETE CASCADE
) STRICT, WITHOUT ROWID;
CREATE INDEX card_lines_transaction ON card_lines (transaction_id);
