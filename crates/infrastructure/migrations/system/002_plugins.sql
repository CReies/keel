-- The plugins of the whole installation. They are part of the backups like everything else.
CREATE TABLE plugins (
  id TEXT PRIMARY KEY,
  -- Its plugin.json.
  manifest TEXT NOT NULL,
  -- WebAssembly.
  code BLOB NOT NULL,
  -- SHA-256 of the file it came in.
  fingerprint TEXT NOT NULL,
  source TEXT NOT NULL CHECK (source IN ('official','file')),
  installed_at INTEGER NOT NULL
) STRICT;
