-- The companions of the Banker that this person brought. They are only theirs.
CREATE TABLE companions (
  id TEXT PRIMARY KEY,
  -- Its plugin.json.
  manifest TEXT NOT NULL,
  -- A PNG in base64, already checked.
  picture TEXT NOT NULL,
  added_at INTEGER NOT NULL
) STRICT;
