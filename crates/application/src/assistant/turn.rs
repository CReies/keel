use super::conversations::Incoming;
use super::instructions::instructions;
use super::mask::mask_cards;
use super::model::{Call, Item, Reply, ToolResult};
use super::photos::Photos;
use super::proposals::{Change, Similar, Stored};
use super::settings::Active;
use super::suggest::propose;
use super::tools::{Book, Outcome, Told};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::transactions::TransactionInput;
use serde_json::json;
use std::sync::Arc;

/// Times it may ask the model for one message.
const ROUNDS: usize = 6;
/// A proposal of this turn, not saved yet.
pub struct Draft {
    pub number: i64,
    pub input: TransactionInput,
    /// The open proposal it replaces.
    pub corrects: Option<String>,
    pub change: Option<Change>,
    /// The photos that go with it.
    pub files: Vec<String>,
}

pub trait Turn: Sync {
    fn ask(
        &self,
        active: &Active,
        system: String,
        items: Vec<Item>,
    ) -> impl Future<Output = AppResult<(Reply, Vec<Item>)>> + Send;
    fn check_budget(&self) -> impl Future<Output = AppResult<()>> + Send;
    fn call(
        &self,
        book: Arc<Book>,
        call: Call,
    ) -> impl Future<Output = AppResult<Told<Outcome>>> + Send;
    fn current(
        &self,
        id: String,
    ) -> impl Future<Output = AppResult<Option<(TransactionInput, i64)>>> + Send;
    fn preview(
        &self,
        tried: TransactionInput,
        ignored: Option<String>,
        changed: Option<Change>,
    ) -> impl Future<Output = AppResult<Told<Vec<Similar>>>> + Send;
}

pub struct Context {
    pub book: Book,
    pub open: Vec<Stored>,
    pub items: Vec<Item>,
    pub photos: Photos,
    /// How they call it, if they gave it a name.
    pub name: Option<String>,
}

pub async fn answer(
    e: &impl Turn,
    context: Context,
    active: &Active,
    m: &mut Incoming,
    transcribing: bool,
) -> AppResult<(String, Vec<Draft>)> {
    let Context { book, open, mut items, photos, name } = context;
    let mut next = open.iter().map(|p| p.number).max().unwrap_or(0) + 1;
    let system = instructions(&book, &open, name.as_deref());
    let text = match photos.labels().get(m.id.as_str()) {
        Some(label) => format!("({label}) {}", m.text).trim().to_owned(),
        None => m.text.clone(),
    };
    items.push(Item::User { text, photos: std::mem::take(&mut m.photos) });

    let mut drafts: Vec<Draft> = vec![];
    let mut said = String::new();
    // The book and what is open do not change during the turn.
    let shared = Arc::new(book);
    for round in 0..ROUNDS {
        // Transcription and each tool round are billed separately.
        if transcribing || round > 0 {
            e.check_budget().await?;
        }

        let (reply, back) = e.ask(active, system.clone(), items).await?;
        items = back;
        if reply.refused {
            return Err(AppError::Invalid(ErrorCode::AssistantRefused));
        }
        said = reply.text.trim().to_owned();
        if reply.calls.is_empty() || round + 1 == ROUNDS {
            break;
        }
        items.push(Item::Raw(reply.raw));
        let mut results = vec![];
        for call in reply.calls {
            let call_id = call.id.clone();

            let outcome = e.call(shared.clone(), call).await?;
            let answer = match outcome {
                Ok(Outcome::Answer(v)) => Ok(v),
                Ok(Outcome::Proposed(p)) => {
                    propose(e, &open, &mut drafts, next, *p, &photos, &m.id)
                        .await?
                        .inspect(|_| next += 1)
                }
                Err(why) => Err(why),
            };
            let content = answer.unwrap_or_else(|why| json!({"error":why}));
            results.push(ToolResult { call_id, content: mask_cards(&content.to_string()) });
        }
        items.push(Item::Results(results));
    }
    if said.is_empty() {
        if drafts.is_empty() {
            return Err(AppError::Invalid(ErrorCode::AssistantUnavailable));
        }
        said = "Revisa y confirma:".into();
    }
    Ok((said, drafts))
}
