//! One message and its answer.

use super::proposals::{self, Change, ProposalStatus, Similar};
use super::provider::{Call, Item, LanguageModel, Media, Remote, Reply, Usage};
use super::settings::{self, Active};
use super::tools::{self, Book, Outcome, Told};
use super::{Attachment, Incoming, check_conversation, error_text};
use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::files::{self, Owner};
use crate::sqlite::Sqlite;
use keel_application::assistant::{
    photos::Photos,
    turn::{self, Context, Draft, Turn},
};
use keel_application::error::AppResult;
mod history;
mod receive;
use keel_application::assistant::conversations::{MAX_TEXT, title};
use keel_application::assistant::mask::mask_cards;
use keel_application::transactions::{self, TransactionInput};
pub use receive::receive;

use rusqlite::{Connection, params};
use std::sync::Arc;
use uuid::Uuid;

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

async fn run(e: &AppState, mut m: Incoming) -> ApiResult<()> {
    let state = e.clone();
    let active = e.db.read(move |c| settings::ready(c, &state)).await?;
    let transcribing = m.voice.is_some();
    if let Some(voice) = m.voice.take() {
        m.text = listen(e, &active, voice, &m).await?;
    }

    let context = history::load(e, &m).await?;
    let (said, drafts) = turn::answer(e, context, &active, &mut m, transcribing).await?;
    finish(e, m, said, drafts).await
}

impl Turn for AppState {
    async fn check_budget(&self) -> AppResult<()> {
        Ok(settings::check_budget(self).await?)
    }
    async fn current(&self, id: String) -> AppResult<Option<(TransactionInput, i64)>> {
        Ok(self.db.read(move |c| Ok(transactions::as_input(&Sqlite(c), &id)?)).await?)
    }
    async fn call(&self, book: Arc<Book>, call: Call) -> AppResult<Told<Outcome>> {
        Ok(self.db.read(move |c| Ok(tools::run(&Sqlite(c), &book, &call)?)).await?)
    }
    async fn ask(
        &self,
        active: &Active,
        system: String,
        items: Vec<Item>,
    ) -> AppResult<(Reply, Vec<Item>)> {
        let e = self;
        let endpoint = active.endpoint.clone();
        let (reply, back): (keel_application::error::AppResult<Reply>, _) = blocking(move || {
            let reply = Remote.ask(&endpoint, &system, &items, &tools::all());
            Ok((reply, items))
        })
        .await?;
        let reply = reply?;
        let state = e.clone();
        let (model, usage) = (active.endpoint.model.clone(), reply.usage);
        let cost = usage.cost(active.price);
        e.db.write(move |c| record(c, &state, "ask", &model, usage, 0, cost)).await?;

        Ok((reply, back))
    }
    async fn preview(
        &self,
        tried: TransactionInput,
        ignored: Option<String>,
        changed: Option<Change>,
    ) -> AppResult<Told<Vec<Similar>>> {
        let e = self;
        let now = e.clock.seconds();
        let checked =
            e.db.preview(move |c| {
                if let Some(id) = &ignored {
                    proposals::set_status(c, id, "replaced")?;
                }
                let own = changed.as_ref().map_or(&tried.id, |k| &k.transaction_id);
                let similar = proposals::similar(c, &tried, own, now)?;
                match &changed {
                    Some(k) => drop(keel_application::assistant::decisions::apply(
                        &Sqlite(c),
                        k,
                        &tried,
                        now,
                    )?),
                    None => transactions::record(&Sqlite(c), &tried, now)?,
                }
                Ok(similar)
            })
            .await;

        match checked {
            Ok(similar) => Ok(Ok(similar)),
            Err(x @ ApiError::Internal(_)) => Err(x.into()),
            Err(x) => Ok(Err(format!("Keel does not accept it: {}", error_text(&x)))),
        }
    }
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
