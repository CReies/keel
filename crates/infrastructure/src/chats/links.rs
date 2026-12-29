//! The bot of each service and whom it answers. The tables of all of them are the same.

use super::{Identity, Service};
use crate::error::ApiResult;
use crate::session::random;
use crate::{AppState, Hub};
use keel_application::Database;
use keel_application::chats::{CODE_LASTS, code_in};
use keel_application::language::Language;
use rusqlite::{Connection, OptionalExtension, params};

pub struct Bot {
    pub token: String,
    pub app_id: String,
    pub name: String,
}

pub fn saved_bot(c: &Connection, s: Service) -> ApiResult<Option<Bot>> {
    let sql = format!("SELECT token, app_id, bot_name FROM {}_bot WHERE id = 1", s.code());
    let row = |f: &rusqlite::Row| Ok(Bot { token: f.get(0)?, app_id: f.get(1)?, name: f.get(2)? });
    Ok(c.query_row(&sql, [], row).optional()?)
}

pub fn save_bot(c: &Connection, s: Service, sealed: &str, bot: &Identity) -> ApiResult<()> {
    let sql = format!(
        "INSERT INTO {0}_bot (id, token, app_id, bot_name) VALUES (1, ?1, ?2, ?3)
         ON CONFLICT (id) DO UPDATE SET token = excluded.token, app_id = excluded.app_id,
           bot_name = excluded.bot_name WHERE {0}_bot.id = 1",
        s.code()
    );
    c.execute(&sql, [sealed, &bot.id, &bot.name])?;
    Ok(())
}

/// Without a bot nobody stays linked.
pub fn forget_bot(c: &Connection, s: Service) -> ApiResult<()> {
    c.execute(&format!("DELETE FROM {}_bot WHERE id = 1", s.code()), [])?;
    c.execute(&format!("DELETE FROM {}_links WHERE user_id IS NOT NULL", s.code()), [])?;
    Ok(())
}

pub fn purpose(s: Service) -> String {
    format!("{}-token", s.code())
}

/// Where the service answers and the token of the bot, if there is one that can be read.
pub async fn token(h: &Hub, s: Service) -> ApiResult<Option<(String, String)>> {
    let Some(base) = s.base(&h.config) else { return Ok(None) };
    let secrets = h.secrets.clone();
    let token = h
        .system
        .read(move |c| match saved_bot(c, s)? {
            Some(b) => secrets.open(&purpose(s), &b.token),
            None => Ok(None),
        })
        .await?;
    Ok(token.map(|t| (base, t)))
}

pub fn set_code(c: &Connection, s: Service, user: &str, now: i64) -> ApiResult<()> {
    let sql = format!(
        "INSERT INTO {}_links (user_id, code, code_expires_at) VALUES (?1, ?2, ?3)
         ON CONFLICT (user_id) DO UPDATE SET code = excluded.code,
           code_expires_at = excluded.code_expires_at",
        s.code()
    );
    c.execute(&sql, params![user, random::<5>()?, now + CODE_LASTS])?;
    Ok(())
}

pub fn is_linked(c: &Connection, s: Service, user: &str) -> ApiResult<bool> {
    let sql =
        format!("SELECT 1 FROM {0}_links WHERE user_id = ?1 AND {0}_id IS NOT NULL", s.code());
    Ok(c.prepare(&sql)?.exists([user])?)
}

pub fn unlink(c: &Connection, s: Service, user: &str) -> ApiResult<()> {
    c.execute(&format!("DELETE FROM {}_links WHERE user_id = ?1", s.code()), [user])?;
    Ok(())
}

/// The account of the service that this user linked, and the code while it lasts.
pub fn link_of(
    c: &Connection,
    s: Service,
    user: &str,
    now: i64,
) -> ApiResult<(Option<String>, Option<String>)> {
    let sql = format!(
        "SELECT {0}_name, CASE WHEN code_expires_at > ?2 THEN code END
         FROM {0}_links WHERE user_id = ?1",
        s.code()
    );
    let row = |f: &rusqlite::Row| Ok((f.get(0)?, f.get(1)?));
    Ok(c.query_row(&sql, params![user, now], row).optional()?.unwrap_or_default())
}

/// Whose finances an account of the service may see, if any.
pub async fn owner_of(h: &Hub, s: Service, account: &str) -> ApiResult<Option<AppState>> {
    let account = account.to_owned();
    let user: Option<String> = h
        .system
        .read(move |c| {
            let sql = format!(
                "SELECT l.user_id FROM {0}_links l JOIN users u ON u.id = l.user_id
                 WHERE l.{0}_id = ?1 AND u.active = 1",
                s.code()
            );
            Ok(c.prepare_cached(&sql)?.query_row([account], |f| f.get(0)).optional()?)
        })
        .await?;
    match user {
        Some(user) => Ok(Some(h.person(&user).await?)),
        None => Ok(None),
    }
}

/// What to speak to someone in. A failure to read it does not leave them without an answer.
pub async fn language_of(e: &AppState) -> Language {
    e.finances().read(|s| s.language()).await.unwrap_or_default()
}

pub enum Who {
    /// It has just written its code.
    Met(Language),
    Known(Box<AppState>),
    /// Nobody knows it. Someone may be about to write their code.
    Unknown {
        waiting: bool,
    },
}

/// Whose finances a message is about. The code of a user is also attended to here, whoever writes
/// it: it never reaches the model.
pub async fn who(h: &Hub, s: Service, account: &str, name: &str, text: &str) -> ApiResult<Who> {
    let (id, code, now) = (account.to_owned(), code_in(text), h.clock.seconds());
    let name: String = name.chars().take(60).collect();
    let (met, waiting) = h
        .system
        .write(move |c| {
            let t = s.code();
            let sql = format!(
                "SELECT l.user_id FROM {t}_links l JOIN users u ON u.id = l.user_id
                 WHERE l.code = ?1 AND l.code_expires_at > ?2 AND u.active = 1"
            );
            let user: Option<String> =
                c.prepare_cached(&sql)?.query_row(params![code, now], |f| f.get(0)).optional()?;
            let Some(user) = user else {
                let sql = format!(
                    "SELECT 1 FROM {t}_links WHERE {t}_id IS NULL AND code_expires_at > ?1"
                );
                return Ok((false, c.prepare_cached(&sql)?.exists([now])?));
            };
            // One account sees the finances of only one user: the last code wins.
            let sql = format!("DELETE FROM {t}_links WHERE {t}_id = ?1 AND user_id <> ?2");
            c.execute(&sql, [&id, &user])?;
            let sql = format!(
                "UPDATE {t}_links SET {t}_id = ?2, {t}_name = ?3, code = NULL,
                   code_expires_at = NULL, conversation_id = NULL WHERE user_id = ?1"
            );
            c.execute(&sql, [&user, &id, &name])?;
            Ok((true, false))
        })
        .await?;
    Ok(match owner_of(h, s, account).await? {
        Some(e) if met => Who::Met(language_of(&e).await),
        Some(e) => Who::Known(Box::new(e)),
        None => Who::Unknown { waiting },
    })
}

pub async fn set_conversation(
    h: &Hub,
    s: Service,
    e: &AppState,
    id: Option<String>,
) -> ApiResult<()> {
    let user = e.user.clone();
    h.system
        .write(move |c| {
            let sql =
                format!("UPDATE {}_links SET conversation_id = ?2 WHERE user_id = ?1", s.code());
            c.execute(&sql, params![&*user, id])?;
            Ok(())
        })
        .await
}

pub async fn last_conversation(h: &Hub, s: Service, e: &AppState) -> ApiResult<Option<String>> {
    let user = e.user.clone();
    h.system
        .read(move |c| {
            let sql = format!("SELECT conversation_id FROM {}_links WHERE user_id = ?1", s.code());
            Ok(c.query_row(&sql, [&*user], |f| f.get(0)).optional()?.flatten())
        })
        .await
}
