-- What an investment account holds. Its entries are only the money that goes in and out of it:
-- the cash left and the value are calculated from here.
CREATE TABLE cdts (
  id TEXT PRIMARY KEY,
  account_id TEXT NOT NULL REFERENCES accounts(id),
  name TEXT NOT NULL,
  -- JSON, like the terms of a card.
  terms TEXT NOT NULL,
  -- The transfer that funded it, if Keel recorded it.
  transaction_id TEXT REFERENCES transactions(id) ON DELETE SET NULL,
  renewed_from TEXT REFERENCES cdts(id) ON DELETE SET NULL,
  -- What was really received when it ended: capital and net interest.
  closed_on TEXT,
  closed_amount INTEGER CHECK (closed_amount >= 0),
  closed_transaction_id TEXT REFERENCES transactions(id) ON DELETE SET NULL,
  version INTEGER NOT NULL DEFAULT 1,
  created_at INTEGER NOT NULL,
  CHECK ((closed_on IS NULL) = (closed_amount IS NULL))
) STRICT;
CREATE INDEX cdts_account ON cdts (account_id);

-- Interest received before the maturity. The key prevents receiving one twice.
CREATE TABLE cdt_payments (
  cdt_id TEXT NOT NULL REFERENCES cdts(id) ON DELETE CASCADE,
  date TEXT NOT NULL,
  received_on TEXT NOT NULL,
  amount INTEGER NOT NULL CHECK (amount > 0),
  transaction_id TEXT REFERENCES transactions(id) ON DELETE SET NULL,
  PRIMARY KEY (cdt_id, date)
) STRICT, WITHOUT ROWID;

CREATE TABLE assets (
  id TEXT PRIMARY KEY,
  account_id TEXT NOT NULL REFERENCES accounts(id),
  name TEXT NOT NULL,
  kind TEXT NOT NULL CHECK (kind IN ('fund','stock')),
  -- Entity, business, compartment and participation in the public source. Empty if its price is typed.
  fund_code TEXT,
  version INTEGER NOT NULL DEFAULT 1,
  created_at INTEGER NOT NULL,
  UNIQUE (account_id, name)
) STRICT;

CREATE TABLE operations (
  id TEXT PRIMARY KEY,
  asset_id TEXT NOT NULL REFERENCES assets(id),
  date TEXT NOT NULL,
  kind TEXT NOT NULL CHECK (kind IN ('buy','sell','dividend')),
  -- Exact decimals, as text.
  units TEXT NOT NULL,
  amount INTEGER NOT NULL,
  fee INTEGER NOT NULL,
  fx TEXT,
  version INTEGER NOT NULL DEFAULT 1,
  created_at INTEGER NOT NULL
) STRICT;
CREATE INDEX operations_asset ON operations (asset_id, date);

-- A typed price is never replaced by the source's.
CREATE TABLE asset_prices (
  asset_id TEXT NOT NULL REFERENCES assets(id) ON DELETE CASCADE,
  date TEXT NOT NULL,
  price TEXT NOT NULL,
  source TEXT NOT NULL CHECK (source IN ('manual','official')),
  PRIMARY KEY (asset_id, date)
) STRICT, WITHOUT ROWID;

-- Pesos for each unit of the currency, from that day until the next one known.
CREATE TABLE exchange_rates (
  currency TEXT NOT NULL CHECK (currency IN ('USD','EUR')),
  date TEXT NOT NULL,
  rate TEXT NOT NULL,
  source TEXT NOT NULL CHECK (source IN ('manual','official')),
  PRIMARY KEY (currency, date)
) STRICT, WITHOUT ROWID;

-- When each source answered for the last time: 'trm' or the identifier of an asset.
CREATE TABLE price_checks (
  source TEXT PRIMARY KEY,
  succeeded_at INTEGER,
  failed INTEGER NOT NULL DEFAULT 0 CHECK (failed IN (0,1))
) STRICT, WITHOUT ROWID;
