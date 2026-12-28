-- Each person has a country and a main currency, and an account can be in any other. Only the rule
-- that knew three currencies changes: no row moves. It is how SQLite documents changing a CHECK
-- (https://sqlite.org/lang_altertable.html, "Making Other Kinds Of Table Schema Changes").
PRAGMA writable_schema = ON;
UPDATE sqlite_schema
SET sql = replace(sql, 'currency IN (''COP'',''USD'',''EUR'')', 'currency GLOB ''[A-Z][A-Z][A-Z]''')
WHERE type = 'table' AND name IN ('accounts', 'goals', 'budgets');
PRAGMA writable_schema = RESET;

-- How much of the main currency each unit of the other one is, from that day until the next one
-- known. Those of another main currency stay, in case the person goes back to it.
-- It takes the place of `exchange_rates`, that was only of pesos and stays as it was.
CREATE TABLE currency_rates (
  main TEXT NOT NULL CHECK (main GLOB '[A-Z][A-Z][A-Z]'),
  currency TEXT NOT NULL CHECK (currency GLOB '[A-Z][A-Z][A-Z]' AND currency <> main),
  date TEXT NOT NULL,
  rate TEXT NOT NULL,
  source TEXT NOT NULL CHECK (source IN ('manual','official')),
  PRIMARY KEY (main, currency, date)
) STRICT, WITHOUT ROWID;
INSERT INTO currency_rates SELECT 'COP', currency, date, rate, source FROM exchange_rates;

-- The main currency its rate is in.
ALTER TABLE operations ADD COLUMN fx_main TEXT NOT NULL DEFAULT 'COP';

-- Whoever already used Keel stays as they were, without being asked.
INSERT INTO settings (key, value)
  SELECT 'region', '{"country":"CO","currency":"COP","zone":"America/Bogota","numbers":"comma","tax":{"name":"4x1000","percent":"0.4"}}'
  WHERE EXISTS (SELECT 1 FROM accounts);
