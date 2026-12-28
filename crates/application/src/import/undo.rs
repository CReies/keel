//! What an import did, and what undoing it means.

pub struct LogEntry {
    pub kind: String,
    pub key: String,
    pub entity: String,
    pub effect: String,
    pub detail: Option<String>,
}

pub enum UndoTransaction<'a> {
    Delete,
    Separate,
    Unverify(&'a str),
    Keep,
}

impl LogEntry {
    pub fn undo_transaction(&self) -> UndoTransaction<'_> {
        match self.effect.as_str() {
            "created" => UndoTransaction::Delete,
            "converted" => UndoTransaction::Separate,
            "verified" => UndoTransaction::Unverify(self.account()),
            _ => UndoTransaction::Keep,
        }
    }

    pub fn account(&self) -> &str {
        self.key.split('|').next().unwrap_or_default()
    }

    pub fn closing(&self) -> Option<(&str, &str)> {
        self.key.split_once('|')
    }

    pub fn was_created(&self) -> bool {
        self.effect == "created"
    }
}
