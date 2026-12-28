//! A message and its answer, whatever the service it comes from.

use super::{Service, links};
use crate::assistant::{
    self, Book, ChatRole, Incoming, MessageStatus, ProposalView, confirm_one, resolve_cancel,
    undo_one,
};
use crate::error::ApiResult;
use crate::sqlite::Sqlite;
use crate::{AppState, Hub};
use keel_application::chats::{Action, SILENCE};
use rusqlite::{Connection, params};
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use tokio::sync::mpsc;
use uuid::Uuid;

pub const WELCOME: &str = "Listo, ya te reconozco y te respondo solo sobre tus finanzas. Cuéntame qué compraste, \
     mándame la foto del recibo o una nota de voz, o hazme una pregunta. Escribe «nueva» \
     para empezar otra conversación.";
pub const ASK_FOR_CODE: &str =
    "Hola. Para empezar, escríbeme el código que aparece en Keel, en los ajustes del Banker.";
pub const NEW: &str = "Listo, conversación nueva. La anterior sigue en Keel.";
pub const GO_ON: &str = "Listo, sigue este mes. Vuelve a enviarme el mensaje.";
pub const PRIVATE: &str = "Este bot es privado.";
pub const LIMIT: &str = "Llegaste al tope del mes que pusiste en Keel. Si quieres, sigue y vuelve a enviarme el mensaje.";
pub const LIMIT_BUTTON: &str = "Seguir usándolo este mes";
/// What that button says when it is pressed.
pub const UNLOCK: &str = "unlock";

/// The messages of each user wait only for their own: one at a time and in order, since the photo
/// and its explanation may come separately.
pub struct Lines<T>(HashMap<String, mpsc::Sender<T>>);

impl<T> Default for Lines<T> {
    fn default() -> Self {
        Self(HashMap::new())
    }
}

impl<T> Lines<T> {
    /// `start` attends to the line of someone the first time they write.
    pub fn send(&mut self, user: &str, item: T, start: impl FnOnce(mpsc::Receiver<T>)) {
        let line = self.0.entry(user.to_owned()).or_insert_with(|| {
            let (line, next) = mpsc::channel(100);
            start(next);
            line
        });
        if line.try_send(item).is_err() {
            tracing::warn!("too many chat messages at once: one was ignored");
        }
    }
}

/// The same message always gets the same identifier: if the service repeats it, nothing is repeated.
pub fn message_id(s: Service, id: &str) -> String {
    let hash = Sha256::digest(format!("{}:{id}", s.code()));
    let mut bytes = [0_u8; 16];
    bytes.copy_from_slice(&hash[..16]);
    uuid::Builder::from_custom_bytes(bytes).into_uuid().to_string()
}

/// Each service has its own limit for a message.
pub fn split(content: &str, size: usize) -> Vec<String> {
    let chars: Vec<char> = content.chars().collect();
    chars.chunks(size).map(|part| part.iter().collect()).collect()
}

pub struct Answer {
    /// What was understood of a recording.
    pub heard: Option<String>,
    /// The code of the error, if it could not be answered.
    pub failure: Option<String>,
    pub said: Vec<(String, Vec<ProposalView>)>,
    pub book: Book,
}

/// Goes on with the last conversation, unless it was long ago. `None` if it was already answered.
pub async fn answer(
    h: &Hub,
    s: Service,
    e: &AppState,
    mut message: Incoming,
) -> ApiResult<Option<Answer>> {
    let was_voice = message.voice.is_some();
    let now = e.clock.seconds();
    let last = links::last_conversation(h, s, e).await?;
    let recent =
        e.db.read(move |c| {
            let Some(id) = last else { return Ok(None) };
            let sql = "SELECT 1 FROM conversations WHERE id = ?1 AND updated_at > ?2";
            Ok(c.prepare_cached(sql)?.exists(params![id, now - SILENCE])?.then_some(id))
        })
        .await?;
    let conversation = recent.unwrap_or_else(|| Uuid::now_v7().to_string());
    message.conversation_id.clone_from(&conversation);
    let id = message.id.clone();
    let Some(message) = assistant::receive(e, message).await? else { return Ok(None) };
    links::set_conversation(h, s, e, Some(conversation.clone())).await?;
    assistant::answer(e, message).await;

    let state = e.clone();
    let (talk, book) =
        e.db.read(move |c| {
            let talk = assistant::read(c, &conversation, state.clock.seconds())?;
            Ok((talk, Book::read(&Sqlite(c), state.clock.today())?))
        })
        .await?;
    let mut after = talk.messages.into_iter().skip_while(|x| x.id != id);
    let Some(mine) = after.next() else { return Ok(None) };
    let failure = (mine.status == MessageStatus::Failed).then(|| {
        // The web has the reason with its text; here it is told from its code.
        let code = mine.error.as_ref().and_then(|x| x["code"].as_str());
        code.unwrap_or_default().to_owned()
    });
    let said = if failure.is_some() {
        vec![]
    } else {
        let mine = after.take_while(|x| x.role == ChatRole::Assistant);
        mine.map(|x| (x.text, x.proposals)).collect()
    };
    let heard = Some(mine.text).filter(|t| was_voice && !t.is_empty());
    Ok(Some(Answer { heard, failure, said, book }))
}

/// What a button does, and how the proposal is afterwards.
pub fn press(
    c: &Connection,
    e: &AppState,
    action: &Action,
    id: &str,
) -> ApiResult<(Book, ProposalView)> {
    match action {
        Action::Confirm => drop(confirm_one(c, e, id, None)?),
        Action::Cancel => resolve_cancel(c, e, id)?,
        Action::Undo => undo_one(c, e, id)?,
        _ => {}
    }
    let book = Book::read(&Sqlite(c), e.clock.today())?;
    Ok((book, assistant::view(c, id, e.clock.seconds())?))
}

/// Goes past the limit until the month ends.
pub async fn go_on(e: &AppState) -> ApiResult<()> {
    let state = e.clone();
    e.db.write(move |c| assistant::go_past_limit(c, &state)).await
}
