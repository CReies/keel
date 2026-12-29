-- Each person chooses the language Keel speaks to them. Whoever already used it keeps Spanish, the
-- only one there was.
INSERT INTO settings (key, value)
  SELECT 'language', 'es' WHERE EXISTS (SELECT 1 FROM accounts);
