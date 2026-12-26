-- Receipts, invoices and any other document. They live here and not in a folder: that way the backups
-- have them, and each person only reaches their own.
CREATE TABLE files (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  mime TEXT NOT NULL,
  size INTEGER NOT NULL,
  created_at INTEGER NOT NULL,
  -- Last: what goes before is read without going through it.
  content BLOB NOT NULL
) STRICT;

CREATE TABLE transaction_files (
  transaction_id TEXT NOT NULL REFERENCES transactions(id) ON DELETE CASCADE,
  file_id TEXT NOT NULL REFERENCES files(id) ON DELETE CASCADE,
  PRIMARY KEY (transaction_id, file_id)
) STRICT, WITHOUT ROWID;
CREATE INDEX transaction_files_file ON transaction_files (file_id);

-- The photos of a message to the assistant.
CREATE TABLE message_files (
  message_id TEXT NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
  file_id TEXT NOT NULL REFERENCES files(id) ON DELETE CASCADE,
  PRIMARY KEY (message_id, file_id)
) STRICT, WITHOUT ROWID;
CREATE INDEX message_files_file ON message_files (file_id);

-- Those that go with the transaction once it is confirmed.
CREATE TABLE proposal_files (
  proposal_id TEXT NOT NULL REFERENCES proposals(id) ON DELETE CASCADE,
  file_id TEXT NOT NULL REFERENCES files(id) ON DELETE CASCADE,
  PRIMARY KEY (proposal_id, file_id)
) STRICT, WITHOUT ROWID;
CREATE INDEX proposal_files_file ON proposal_files (file_id);

-- A file that nothing names anymore is deleted.
CREATE TRIGGER transaction_files_gone AFTER DELETE ON transaction_files BEGIN
  DELETE FROM files WHERE id = OLD.file_id
    AND NOT EXISTS (SELECT 1 FROM transaction_files WHERE file_id = OLD.file_id)
    AND NOT EXISTS (SELECT 1 FROM message_files WHERE file_id = OLD.file_id)
    AND NOT EXISTS (SELECT 1 FROM proposal_files WHERE file_id = OLD.file_id);
END;
CREATE TRIGGER message_files_gone AFTER DELETE ON message_files BEGIN
  DELETE FROM files WHERE id = OLD.file_id
    AND NOT EXISTS (SELECT 1 FROM transaction_files WHERE file_id = OLD.file_id)
    AND NOT EXISTS (SELECT 1 FROM message_files WHERE file_id = OLD.file_id)
    AND NOT EXISTS (SELECT 1 FROM proposal_files WHERE file_id = OLD.file_id);
END;
CREATE TRIGGER proposal_files_gone AFTER DELETE ON proposal_files BEGIN
  DELETE FROM files WHERE id = OLD.file_id
    AND NOT EXISTS (SELECT 1 FROM transaction_files WHERE file_id = OLD.file_id)
    AND NOT EXISTS (SELECT 1 FROM message_files WHERE file_id = OLD.file_id)
    AND NOT EXISTS (SELECT 1 FROM proposal_files WHERE file_id = OLD.file_id);
END;
