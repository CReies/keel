-- What the user explained about the places the banks name in their notifications: it is asked only once.
CREATE TABLE concepts (
  -- As the bank writes it.
  place TEXT NOT NULL COLLATE NOCASE,
  kind TEXT NOT NULL CHECK (kind IN ('income','expense')),
  description TEXT NOT NULL,
  category_id TEXT REFERENCES categories(id) ON DELETE SET NULL,
  -- The next ones are recorded without asking.
  automatic INTEGER NOT NULL CHECK (automatic IN (0,1)),
  PRIMARY KEY (place, kind)
) STRICT, WITHOUT ROWID;

-- The account of each product of a bank, by the name the app gives it.
CREATE TABLE bank_products (
  name TEXT PRIMARY KEY,
  account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE
) STRICT, WITHOUT ROWID;
