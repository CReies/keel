use crate::error::ApiResult;
use rusqlite::{Connection, OptionalExtension};

/// What a Keel of a single person kept with its finances and now is of the installation.
pub(super) struct Old {
    pub(super) password: Option<String>,
    pub(super) sessions: Vec<OldSession>,
    pub(super) bot: Option<OldBot>,
}

pub(super) struct OldSession {
    pub(super) fingerprint: String,
    pub(super) created_at: i64,
    pub(super) expires_at: i64,
    pub(super) seen_at: i64,
    pub(super) device: Option<String>,
}

pub(super) struct OldBot {
    pub(super) token: String,
    pub(super) app_id: String,
    pub(super) bot_name: String,
    pub(super) user_id: Option<String>,
    pub(super) user_name: Option<String>,
    pub(super) conversation_id: Option<String>,
}

impl Old {
    pub(super) fn read(c: &Connection) -> ApiResult<Self> {
        let password = c
            .query_row("SELECT value FROM settings WHERE key = 'password'", [], |f| f.get(0))
            .optional()?;
        let sessions = c
            .prepare(
                "SELECT s.fingerprint, s.created_at, s.expires_at, coalesce(s.seen_at, s.created_at),
                        s.device
                 FROM sessions s JOIN settings g ON g.key = 'generation' AND g.value = s.generation",
            )?
            .query_map([], |f| {
                Ok(OldSession {
                    fingerprint: f.get(0)?,
                    created_at: f.get(1)?,
                    expires_at: f.get(2)?,
                    seen_at: f.get(3)?,
                    device: f.get(4)?,
                })
            })?
            .collect::<Result<_, _>>()?;
        let bot = c
            .query_row(
                "SELECT token, app_id, bot_name, user_id, user_name, conversation_id
                 FROM discord WHERE id = 1",
                [],
                |f| {
                    Ok(OldBot {
                        token: f.get(0)?,
                        app_id: f.get(1)?,
                        bot_name: f.get(2)?,
                        user_id: f.get(3)?,
                        user_name: f.get(4)?,
                        conversation_id: f.get(5)?,
                    })
                },
            )
            .optional()?;
        Ok(Self { password, sessions, bot })
    }
}
