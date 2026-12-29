-- The plugin that knows how to ask for the price of an asset, and the code it is asked by. An asset
-- has these or `fund_code`, never both.
ALTER TABLE assets ADD COLUMN price_plugin TEXT;
ALTER TABLE assets ADD COLUMN price_code TEXT;

-- An import also brings assets and operations, and remembers the account of each platform and which
-- asset is the one that it calls by each code. Only the rule of `kind` changes: no row moves. It is
-- how SQLite documents changing a CHECK
-- (https://sqlite.org/lang_altertable.html, "Making Other Kinds Of Table Schema Changes").
PRAGMA writable_schema = ON;
UPDATE sqlite_schema
SET sql = replace(sql, '''closing'',''product''', '''closing'',''product'',''asset'',''operation'',''platform'',''asset_code''')
WHERE type = 'table' AND name = 'imported';
PRAGMA writable_schema = RESET;
