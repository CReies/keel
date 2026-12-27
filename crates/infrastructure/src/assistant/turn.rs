//! One message and its answer.

use super::proposals::{self, Change, ProposalStatus, Stored};
use super::provider::{Item, LanguageModel, Media, Remote, Reply, ToolResult, Usage};
use super::settings::{self, Active};
use super::tools::{self, Book, Outcome, Proposed};
use super::{Attachment, Incoming, MAX_PHOTOS, MAX_TEXT, check_conversation, error_text};
use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::files::{self, Owner};
use crate::sqlite::Sqlite;
use keel_application::assistant::instructions::instructions;
use keel_application::assistant::mask::mask_cards;
use keel_application::transactions::{self, TransactionInput};

use rusqlite::{Connection, OptionalExtension, params};
use serde_json::json;
use std::collections::HashMap;
use uuid::Uuid;

/// Times it may ask the model for one message.
const ROUNDS: usize = 6;
/// What it remembers of a conversation, so that a long one does not cost more and more.
const REMEMBERED: i64 = 30;
const REMEMBERED_TEXT: usize = 24_000;
/// Saves the message. `None` if it was already there and there is nothing left to do.
pub async fn receive(e: &AppState, mut m: Incoming) -> ApiResult<Option<Incoming>> {
    m.text = mask_cards(m.text.trim());
    let attachment = match (m.photos.len(), &m.voice) {
        (0, None) => None,
        (1..=MAX_PHOTOS, None) => Some(Attachment::Photo),
        (0..=MAX_PHOTOS, Some(_)) => Some(Attachment::Voice),
        _ => return Err(ApiError::Invalid(ErrorCode::InvalidData)),
    };
    if m.text.chars().count() > MAX_TEXT {
        return Err(ApiError::Invalid(ErrorCode::TextTooLong));
    }
    let state = e.clone();
    e.db.write(move |c| {
        let now = state.clock.seconds();
        let prior: Option<(String, String, String, Option<String>)> = c
            .query_row(
                "SELECT conversation_id, status, text, attachment FROM messages WHERE id = ?1",
                [&m.id],
                |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?)),
            )
            .optional()?;
        if let Some((conversation, status, text, had)) = &prior {
            if *conversation != m.conversation_id {
                return Err(ApiError::Invalid(ErrorCode::InvalidId));
            }
            if status != "failed" {
                return Ok(None);
            }
            // Its photos were kept, and a recording that was already understood is not needed again.
            let kept = files::of(c, Owner::Message, &m.id)?;
            if !kept.is_empty() {
                m.photos = vec![];
                for f in &kept {
                    m.photos.extend(Media::image(files::content(c, &f.id)?));
                }
            }
            if m.voice.is_none() {
                m.text.clone_from(text);
                let missing = match had.as_deref() {
                    Some("photo") => m.photos.is_empty(),
                    Some(_) => m.text.is_empty(),
                    None => false,
                };
                if missing {
                    return Err(ApiError::Invalid(ErrorCode::MissingFile));
                }
            }
        }
        if m.text.is_empty() && m.photos.is_empty() && m.voice.is_none() {
            return Err(ApiError::Invalid(ErrorCode::InvalidData));
        }
        let active = settings::ready(c, &state)?;
        if !m.photos.is_empty() && !active.reads_images {
            return Err(ApiError::Invalid(ErrorCode::AssistantNoPhotos));
        }
        if m.voice.is_some() && active.voice.is_none() {
            return Err(ApiError::Invalid(ErrorCode::AssistantNoVoice));
        }
        let busy = c
            .prepare_cached("SELECT 1 FROM messages WHERE conversation_id = ?1 AND status = 'pending'")?
            .exists([&m.conversation_id])?;
        if busy {
            return Err(ApiError::Conflict(ErrorCode::AssistantBusy));
        }
        c.execute(
            "INSERT INTO conversations (id, title, created_at, updated_at) VALUES (?1, ?2, ?3, ?3)
             ON CONFLICT DO UPDATE SET updated_at = excluded.updated_at",
            params![m.conversation_id, title(&m.text, attachment), now],
        )?;
        if prior.is_some() {
            c.execute(
                "UPDATE messages SET status = 'pending', error = NULL, text = ?2 WHERE id = ?1",
                [&m.id, &m.text],
            )?;
        } else {
            c.execute(
                "INSERT INTO messages (id, conversation_id, role, text, attachment, status, created_at)
                 VALUES (?1, ?2, 'user', ?3, ?4, 'pending', ?5)",
                params![m.id, m.conversation_id, m.text, attachment.map(Attachment::code), now],
            )?;
        }
        if files::of(c, Owner::Message, &m.id)?.is_empty() {
            let today = state.clock.today();
            for photo in &m.photos {
                let id = Uuid::now_v7().to_string();
                let name = format!("Foto {today}.{}", photo.extension());
                files::keep(c, &id, &name, &photo.bytes, now)?;
                files::link(c, Owner::Message, &m.id, &id)?;
            }
        }
        Ok(Some(m))
    })
    .await
}

fn title(text: &str, attachment: Option<Attachment>) -> String {
    let line = text.lines().next().unwrap_or_default();
    let short: String = line.chars().take(60).collect();
    match attachment {
        _ if !short.is_empty() => short,
        Some(Attachment::Voice) => "Nota de voz".into(),
        _ => "Foto".into(),
    }
}

/// Answers a message that `receive` saved. Whatever happens, the message stops being pending.
pub async fn answer(e: &AppState, m: Incoming) {
    let id = m.id.clone();
    let Err(x) = run(e, m).await else { return };
    if let ApiError::Internal(detail) = &x {
        tracing::error!(%detail, "the assistant could not answer");
    }
    let error = error_text(&x);
    let marked =
        e.db.write(move |c| {
            c.execute(
                "UPDATE messages SET status = 'failed', error = ?2 WHERE id = ?1",
                [&id, &error],
            )?;
            Ok(())
        })
        .await;
    if let Err(x) = marked {
        tracing::error!(error = ?x, "the failed message could not be marked");
    }
}

async fn blocking<T: Send + 'static>(
    f: impl FnOnce() -> ApiResult<T> + Send + 'static,
) -> ApiResult<T> {
    tokio::task::spawn_blocking(f).await.map_err(|e| ApiError::Internal(e.to_string()))?
}

/// A proposal of this turn, not saved yet.
struct Draft {
    number: i64,
    input: TransactionInput,
    /// The open proposal it replaces.
    corrects: Option<String>,
    change: Option<Change>,
    /// The photos that go with it.
    files: Vec<String>,
}

/// The photos of the conversation, which the model names by their number: the first one is 1.
struct Photos {
    list: Vec<Photo>,
}

struct Photo {
    file: String,
    message: String,
    /// It came after the last proposal, so it may be of the next one.
    waiting: bool,
}

impl Photos {
    fn read(c: &Connection, conversation: &str, current: &str) -> ApiResult<Self> {
        let list = c
            .prepare_cached(
                "SELECT f.file_id, m.id, m.seq > coalesce(
                   (SELECT max(x.seq) FROM proposals p JOIN messages x ON x.id = p.message_id
                    WHERE x.conversation_id = ?1), 0)
                 FROM message_files f JOIN messages m ON m.id = f.message_id
                 WHERE m.conversation_id = ?1 AND (m.status = 'done' OR m.id = ?2)
                 ORDER BY m.id = ?2, m.seq, f.file_id",
            )?
            .query_map([conversation, current], |f| {
                Ok(Photo { file: f.get(0)?, message: f.get(1)?, waiting: f.get(2)? })
            })?
            .collect::<Result<_, _>>()?;
        Ok(Self { list })
    }

    /// The numbers of those of each message, as the model reads them: "photo 1" or "photos 1, 2".
    fn labels(&self) -> HashMap<&str, String> {
        let mut labels: HashMap<&str, String> = HashMap::new();
        for (i, p) in self.list.iter().enumerate() {
            labels
                .entry(&p.message)
                .and_modify(|l| *l = format!("{}, {}", l.replacen("photo ", "photos ", 1), i + 1))
                .or_insert_with(|| format!("photo {}", i + 1));
        }
        labels
    }

    /// Those that go with a proposal. If the model does not say, those of this message or, without
    /// any, those that came since the last proposal, together with those it already had.
    fn choose(&self, said: Option<&[i64]>, current: &str, mut had: Vec<String>) -> Vec<String> {
        let numbered = |n: &i64| self.list.get(usize::try_from(*n).ok()?.checked_sub(1)?);
        let said: Vec<_> = said.unwrap_or_default().iter().filter_map(numbered).collect();
        let chosen = if said.is_empty() {
            let own: Vec<_> = self.list.iter().filter(|p| p.message == current).collect();
            if own.is_empty() { self.list.iter().filter(|p| p.waiting).collect() } else { own }
        } else {
            had.clear();
            said
        };
        for p in chosen {
            if !had.contains(&p.file) {
                had.push(p.file.clone());
            }
        }
        had
    }
}

async fn run(e: &AppState, mut m: Incoming) -> ApiResult<()> {
    let state = e.clone();
    let active = e.db.read(move |c| settings::ready(c, &state)).await?;
    let transcribing = m.voice.is_some();
    if let Some(voice) = m.voice.take() {
        m.text = listen(e, &active, voice, &m).await?;
    }

    let state = e.clone();
    let (id, conversation) = (m.id.clone(), m.conversation_id.clone());
    let (book, mut items, open, mut next, photos) =
        e.db.read(move |c| {
            let now = state.clock.seconds();
            let book = Book::read(&Sqlite(c), state.clock.today())?;
            let mut all = proposals::all(c, &conversation, now)?;
            for p in all.iter_mut().filter(|p| p.view.status == ProposalStatus::Confirmed) {
                // It may have been edited in Movimientos since then.
                if let Some((current, _)) = transactions::as_input(&Sqlite(c), p.transaction_id())?
                {
                    p.view.data = current;
                }
            }
            let next = all.iter().map(|p| p.number).max().unwrap_or(0) + 1;
            let photos = Photos::read(c, &conversation, &id)?;
            let items = history(c, &conversation, &id, &photos)?;
            Ok((book, items, all, next, photos))
        })
        .await?;
    let system = instructions(&book, &open);
    let text = match photos.labels().get(m.id.as_str()) {
        Some(label) => format!("({label}) {}", m.text).trim().to_owned(),
        None => m.text.clone(),
    };
    items.push(Item::User { text, photos: std::mem::take(&mut m.photos) });

    let mut drafts: Vec<Draft> = vec![];
    let mut said = String::new();
    // The book and what is open do not change during the turn.
    let shared = std::sync::Arc::new((book, open));
    for round in 0..ROUNDS {
        // Transcription and each tool round are billed separately.
        if transcribing || round > 0 {
            settings::check_budget(e).await?;
        }
        let endpoint = active.endpoint.clone();
        let system = system.clone();
        let (reply, back): (keel_application::error::AppResult<Reply>, _) = blocking(move || {
            let reply = Remote.ask(&endpoint, &system, &items, &tools::all());
            Ok((reply, items))
        })
        .await?;
        items = back;
        let reply = reply?;
        let state = e.clone();
        let (model, usage) = (active.endpoint.model.clone(), reply.usage);
        let cost = usage.cost(active.price);
        e.db.write(move |c| record(c, &state, "ask", &model, usage, 0, cost)).await?;
        if reply.refused {
            return Err(ApiError::Invalid(ErrorCode::AssistantRefused));
        }
        said = reply.text.trim().to_owned();
        if reply.calls.is_empty() || round + 1 == ROUNDS {
            break;
        }
        items.push(Item::Raw(reply.raw));
        let mut results = vec![];
        for call in reply.calls {
            let call_id = call.id.clone();
            let s = shared.clone();
            let outcome = e.db.read(move |c| Ok(tools::run(&Sqlite(c), &s.0, &call)?)).await?;
            let content = match outcome {
                Ok(Outcome::Answer(v)) => v,
                Ok(Outcome::Proposed(p)) => {
                    match propose(e, &shared.1, &mut drafts, next, *p, &photos, &m.id).await? {
                        Ok(v) => {
                            next += 1;
                            v
                        }
                        Err(why) => json!({ "error": why }),
                    }
                }
                Err(why) => json!({ "error": why }),
            };
            results.push(ToolResult { call_id, content: mask_cards(&content.to_string()) });
        }
        items.push(Item::Results(results));
    }
    if said.is_empty() {
        if drafts.is_empty() {
            return Err(ApiError::Invalid(ErrorCode::AssistantUnavailable));
        }
        said = "Revisa y confirma:".into();
    }
    finish(e, m, said, drafts).await
}

/// Turns the recording into text and forgets it.
async fn listen(e: &AppState, active: &Active, voice: Media, m: &Incoming) -> ApiResult<String> {
    let (endpoint, price) =
        active.voice.clone().ok_or(ApiError::Invalid(ErrorCode::AssistantNoVoice))?;
    let model = endpoint.model.clone();
    // If nobody says how long it lasts, by its size as the most compressed voice.
    let by_size = i64::try_from(voice.bytes.len() / 2000).unwrap_or(i64::MAX);
    let heard = blocking(move || Remote.transcribe(&endpoint, &voice).map_err(Into::into)).await?;
    let seconds = heard.seconds.or(m.seconds).unwrap_or(by_size).clamp(1, 3 * 60 * 60);
    let cost = (seconds.saturating_mul(price) + 59) / 60;
    let spoken = mask_cards(&heard.text);
    let mut text = if m.text.is_empty() { spoken } else { format!("{}\n{spoken}", m.text) };
    text = text.trim().chars().take(MAX_TEXT).collect();
    let (state, id, saved) = (e.clone(), m.id.clone(), text.clone());
    let conversation = m.conversation_id.clone();
    e.db.write(move |c| {
        record(c, &state, "listen", &model, Usage::default(), seconds, cost)?;
        c.execute("UPDATE messages SET text = ?2 WHERE id = ?1", [&id, &saved])?;
        c.execute(
            "UPDATE conversations SET title = ?2 WHERE id = ?1 AND title = 'Nota de voz'",
            [&conversation, &title(&saved, Some(Attachment::Voice))],
        )?;
        Ok(())
    })
    .await?;
    if text.is_empty() { Err(ApiError::Invalid(ErrorCode::NothingHeard)) } else { Ok(text) }
}

/// Checks that Keel would accept it, without saving it, and looks for something like it.
async fn propose(
    e: &AppState,
    open: &[Stored],
    drafts: &mut Vec<Draft>,
    number: i64,
    mut proposed: Proposed,
    photos: &Photos,
    message: &str,
) -> ApiResult<Result<serde_json::Value, String>> {
    let (mut replaced, mut change, mut had) = (None, None, vec![]);
    if let Some(n) = proposed.corrects {
        if let Some(i) = drafts.iter().position(|d| d.number == n) {
            let d = drafts.remove(i);
            proposed.keep(&d.input);
            (replaced, change, had) = (d.corrects, d.change, d.files);
        } else if let Some(p) = open.iter().find(|p| p.number == n) {
            // One that is neither open nor saved no longer counts: this is simply a new one.
            let is_open = p.view.status == ProposalStatus::Open;
            if is_open {
                proposed.keep(&p.view.data);
                replaced = Some(p.view.id.clone());
                had = p.view.files.iter().map(|f| f.id.clone()).collect();
            }
            if p.view.status == ProposalStatus::Confirmed || (is_open && p.change.is_some()) {
                let transaction_id = p.transaction_id().to_owned();
                let id = transaction_id.clone();
                let current =
                    e.db.read(move |c| Ok(transactions::as_input(&Sqlite(c), &id)?)).await;
                let (was, version) = match current {
                    Ok(Some(found)) => found,
                    Ok(None) => {
                        return Ok(Err("It is split among several categories: tell the user to \
                                       edit it in Movimientos."
                            .into()));
                    }
                    Err(ApiError::NotFound(_)) => {
                        return Ok(Err("It was deleted. If the user still wants it, propose it \
                                       again without corrects."
                            .into()));
                    }
                    Err(x) => return Err(x),
                };
                let corrects = match &p.change {
                    Some(k) if is_open => k.corrects.clone(),
                    _ => p.view.id.clone(),
                };
                if !is_open {
                    proposed.keep(&was);
                }
                change = Some(Change { transaction_id, corrects, version });
            }
        }
    }
    let mut input = proposed.input;
    input.description = mask_cards(&input.description);
    input.note = mask_cards(&input.note);
    let now = e.clock.seconds();
    let (tried, ignored, changed) = (input.clone(), replaced.clone(), change.clone());
    let checked =
        e.db.preview(move |c| {
            if let Some(id) = &ignored {
                proposals::set_status(c, id, "replaced")?;
            }
            let own = changed.as_ref().map_or(&tried.id, |k| &k.transaction_id);
            let similar = proposals::similar(c, &tried, own, now)?;
            match &changed {
                Some(k) => {
                    drop(keel_application::assistant::decisions::apply(&Sqlite(c), k, &tried, now)?)
                }
                None => transactions::record(&Sqlite(c), &tried, now)?,
            }
            Ok(similar)
        })
        .await;
    let similar = match checked {
        Ok(similar) => similar,
        Err(x @ ApiError::Internal(_)) => return Err(x),
        Err(x) => return Ok(Err(format!("Keel does not accept it: {}", error_text(&x)))),
    };
    let twin = drafts.iter().any(|d| {
        let (a, b) = (&d.input, &input);
        (a.kind, a.amount, a.date, &a.account_id, &a.description)
            == (b.kind, b.amount, b.date, &b.account_id, &b.description)
    });
    if twin {
        return Ok(Err("You already proposed exactly this one.".into()));
    }
    let changes_saved = change.is_some();
    let files = photos.choose(proposed.photos.as_deref(), message, had);
    let kept = files.len();
    drafts.push(Draft { number, input, corrects: replaced, change, files });
    Ok(Ok(json!({ "shown_to_the_user": true, "proposal": number,
        "changes_the_saved_one_when_confirmed": changes_saved, "photos_kept_with_it": kept,
        "possible_duplicates": similar })))
}

async fn finish(e: &AppState, m: Incoming, said: String, drafts: Vec<Draft>) -> ApiResult<()> {
    let state = e.clone();
    e.db.write(move |c| {
        let now = state.clock.seconds();
        // The user may have deleted it while it was being answered.
        check_conversation(c, &m.conversation_id)?;
        let reply = Uuid::now_v7().to_string();
        c.execute(
            "INSERT INTO messages (id, conversation_id, role, text, status, created_at)
             VALUES (?1, ?2, 'assistant', ?3, 'done', ?4)",
            params![reply, m.conversation_id, mask_cards(&said), now],
        )?;
        for d in &drafts {
            if let Some(id) = &d.corrects {
                proposals::set_status(c, id, "replaced")?;
            }
            proposals::save(c, &reply, d.number, &d.input, d.change.as_ref(), &d.files, now)?;
            record(c, &state, "propose", "", Usage::default(), 0, 0)?;
        }
        c.execute("UPDATE messages SET status = 'done', error = NULL WHERE id = ?1", [&m.id])?;
        c.execute(
            "UPDATE conversations SET updated_at = ?2 WHERE id = ?1",
            params![m.conversation_id, now],
        )?;
        Ok(())
    })
    .await
}

/// What it did and what it cost. Never what was said.
pub(super) fn record(
    c: &Connection,
    e: &AppState,
    action: &str,
    model: &str,
    u: Usage,
    seconds: i64,
    cost: i64,
) -> ApiResult<()> {
    c.prepare_cached(
        "INSERT INTO assistant_usage (at, month, action, model, input_tokens, cached_tokens, output_tokens, seconds, cost)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)",
    )?
    .execute(params![
        e.clock.seconds(),
        settings::month_of(e.clock.today()),
        action,
        model,
        u.input,
        u.cached,
        u.output,
        seconds,
        cost
    ])?;
    Ok(())
}

/// The last messages before this one, from oldest to newest and starting with the user.
fn history(
    c: &Connection,
    conversation: &str,
    current: &str,
    photos: &Photos,
) -> ApiResult<Vec<Item>> {
    let labels = photos.labels();
    let rows: Vec<(String, String, String, Option<String>)> = c
        .prepare_cached(
            "SELECT id, role, text, attachment FROM messages
             WHERE conversation_id = ?1 AND status = 'done' AND id <> ?2
             ORDER BY seq DESC LIMIT ?3",
        )?
        .query_map(params![conversation, current, REMEMBERED], |f| {
            Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?))
        })?
        .collect::<Result<_, _>>()?;
    let mut size = 0;
    let mut items: Vec<_> = rows
        .into_iter()
        .take_while(|(_, _, text, _)| {
            size += text.len();
            size <= REMEMBERED_TEXT
        })
        .map(|(id, role, text, attachment)| {
            let photo = match labels.get(id.as_str()) {
                Some(label) => Some(format!("{label}, which you can no longer see")),
                None if attachment.as_deref() == Some("photo") => {
                    Some("a photo that is no longer available".to_owned())
                }
                None => None,
            };
            if role != "user" {
                Item::Assistant(text)
            } else if let Some(photo) = photo {
                let text = format!("({photo}) {text}");
                Item::User { text: text.trim().to_owned(), photos: vec![] }
            } else {
                Item::User { text, photos: vec![] }
            }
        })
        .collect();
    while matches!(items.last(), Some(Item::Assistant(_))) {
        items.pop();
    }
    items.reverse();
    Ok(items)
}
