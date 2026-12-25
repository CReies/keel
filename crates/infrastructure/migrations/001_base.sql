CREATE TABLE settings (
  key TEXT PRIMARY KEY,
  value TEXT NOT NULL
) STRICT, WITHOUT ROWID;
-- Resetting the password raises the generation, and earlier sessions stop being valid.
INSERT INTO settings VALUES ('generation', '1');

CREATE TABLE sessions (
  fingerprint TEXT PRIMARY KEY,
  generation TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  expires_at INTEGER NOT NULL
) STRICT, WITHOUT ROWID;

CREATE TABLE accounts (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL COLLATE NOCASE UNIQUE,
  kind TEXT NOT NULL CHECK (kind IN ('bank','wallet','cash','platform')),
  currency TEXT NOT NULL CHECK (currency IN ('COP','USD','EUR')),
  charges_gmf INTEGER NOT NULL DEFAULT 0 CHECK (charges_gmf IN (0,1)),
  position INTEGER NOT NULL DEFAULT 0,
  archived INTEGER NOT NULL DEFAULT 0 CHECK (archived IN (0,1)),
  version INTEGER NOT NULL DEFAULT 1
) STRICT;

CREATE TABLE categories (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL COLLATE NOCASE,
  kind TEXT NOT NULL CHECK (kind IN ('income','expense')),
  parent_id TEXT REFERENCES categories(id),
  position INTEGER NOT NULL DEFAULT 0,
  archived INTEGER NOT NULL DEFAULT 0 CHECK (archived IN (0,1)),
  system INTEGER NOT NULL DEFAULT 0 CHECK (system IN (0,1))
) STRICT;
CREATE UNIQUE INDEX categories_name ON categories (kind, ifnull(parent_id, ''), name);

CREATE TABLE tags (
  id INTEGER PRIMARY KEY,
  name TEXT NOT NULL COLLATE NOCASE UNIQUE
) STRICT;

CREATE TABLE transactions (
  id TEXT PRIMARY KEY,
  date TEXT NOT NULL CHECK (date GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'),
  kind TEXT NOT NULL CHECK (kind IN ('opening','income','expense','transfer','adjustment')),
  description TEXT NOT NULL DEFAULT '',
  note TEXT NOT NULL DEFAULT '',
  search_text TEXT NOT NULL DEFAULT '',
  -- Fingerprint of the original request: repeating it returns the same transaction.
  request_fingerprint TEXT NOT NULL,
  version INTEGER NOT NULL DEFAULT 1,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  deleted_at INTEGER
) STRICT;
CREATE INDEX transactions_date ON transactions (date DESC, id DESC) WHERE deleted_at IS NULL;

CREATE TABLE entries (
  id INTEGER PRIMARY KEY,
  transaction_id TEXT NOT NULL REFERENCES transactions(id) ON DELETE CASCADE,
  account_id TEXT NOT NULL REFERENCES accounts(id),
  amount INTEGER NOT NULL,
  role TEXT NOT NULL CHECK (role IN ('main','gmf')),
  -- The category goes here so that a purchase can be split among several.
  category_id TEXT REFERENCES categories(id)
) STRICT;
CREATE INDEX entries_transaction ON entries (transaction_id);
CREATE INDEX entries_category ON entries (category_id, transaction_id);
CREATE INDEX entries_account ON entries (account_id, transaction_id, amount);

CREATE TABLE transaction_tags (
  transaction_id TEXT NOT NULL REFERENCES transactions(id) ON DELETE CASCADE,
  tag_id INTEGER NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
  PRIMARY KEY (transaction_id, tag_id)
) STRICT, WITHOUT ROWID;

INSERT INTO categories (id, name, kind, parent_id, position, system) VALUES
  ('cotidianos','Gastos cotidianos','expense',NULL,1,0),
  ('domicilios-y-salidas','Domicilios y salidas','expense','cotidianos',1,0),
  ('mercado','Mercado','expense','cotidianos',2,0),
  ('transporte','Transporte','expense','cotidianos',3,0),
  ('compras','Compras','expense','cotidianos',4,0),
  ('comida','Comida','expense','cotidianos',5,0),
  ('hogar','Hogar y servicios','expense',NULL,2,0),
  ('aseo-y-hogar','Aseo y hogar','expense','hogar',1,0),
  ('internet','Internet','expense','hogar',2,0),
  ('servicios','Servicios','expense','hogar',3,0),
  ('vivienda','Vivienda','expense','hogar',4,0),
  ('bienestar','Bienestar','expense',NULL,3,0),
  ('mascotas','Mascotas','expense','bienestar',1,0),
  ('cuidado-personal','Cuidado personal','expense','bienestar',2,0),
  ('salud','Salud','expense','bienestar',3,0),
  ('ocio','Ocio y desarrollo','expense',NULL,4,0),
  ('suscripciones-y-celular','Suscripciones y celular','expense','ocio',1,0),
  ('viajes','Viajes','expense','ocio',2,0),
  ('educacion','Educación','expense','ocio',3,0),
  ('juegos','Juegos','expense','ocio',4,0),
  ('entretenimiento','Entretenimiento','expense','ocio',5,0),
  ('compromisos','Apoyo y compromisos','expense',NULL,5,0),
  ('regalos-y-donaciones','Regalos y donaciones','expense','compromisos',1,0),
  ('familia','Familia','expense','compromisos',2,0),
  ('financieros','Costos financieros','expense',NULL,6,0),
  ('impuestos','Impuestos','expense','financieros',1,0),
  ('comisiones','Comisiones','expense','financieros',2,0),
  ('intereses','Intereses','expense','financieros',3,0),
  ('gmf','4x1000','expense','financieros',9,1),
  ('ingresos','Ingresos','income',NULL,1,0),
  ('rendimientos','Rendimientos','income',NULL,2,0);
