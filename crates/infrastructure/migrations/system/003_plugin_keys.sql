-- The key that the site of a plugin asks for, encrypted. It goes away with its plugin.
CREATE TABLE plugin_keys (
  plugin_id TEXT PRIMARY KEY REFERENCES plugins(id) ON DELETE CASCADE,
  sealed TEXT NOT NULL
) STRICT;
