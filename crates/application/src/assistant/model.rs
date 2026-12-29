use super::settings::ModelPrice;
use crate::error::AppResult;
use serde_json::Value;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Wire {
    /// OpenAI Responses.
    Responses,
    /// Chat Completions, which many others copy.
    Chat,
    /// Anthropic Messages.
    Messages,
}

/// No `Debug`: the key must not end up in a log.
#[derive(Clone)]
pub struct Endpoint {
    pub wire: Wire,
    pub url: String,
    pub model: String,
    /// Empty: it asks for none.
    pub key: String,
    /// It runs in this network, maybe in a small machine.
    pub local: bool,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Media {
    pub mime: &'static str,
    pub bytes: Vec<u8>,
}

impl Media {
    /// By its first bytes: what the browser or Discord say it is does not count.
    pub fn image(bytes: Vec<u8>) -> Option<Self> {
        let mime = crate::files::mime_of(&bytes);
        mime.starts_with("image/").then_some(Self { mime, bytes })
    }

    pub fn audio(bytes: Vec<u8>) -> Option<Self> {
        let mime = match bytes.as_slice() {
            [b'O', b'g', b'g', b'S', ..] => "audio/ogg",
            [0x1A, 0x45, 0xDF, 0xA3, ..] => "audio/webm",
            [_, _, _, _, b'f', b't', b'y', b'p', ..] => "audio/mp4",
            [b'R', b'I', b'F', b'F', _, _, _, _, b'W', b'A', b'V', b'E', ..] => "audio/wav",
            [b'I', b'D', b'3', ..] | [0xFF, 0xF2 | 0xF3 | 0xFA | 0xFB, ..] => "audio/mpeg",
            _ => return None,
        };
        Some(Self { mime, bytes })
    }

    pub fn extension(&self) -> &'static str {
        match self.mime {
            "image/jpeg" => "jpg",
            "image/png" => "png",
            "image/webp" => "webp",
            "audio/ogg" => "ogg",
            "audio/webm" => "webm",
            "audio/mp4" => "m4a",
            "audio/wav" => "wav",
            _ => "mp3",
        }
    }
}
/// A step of the conversation, in no language in particular.
#[derive(Debug, Clone)]
pub enum Item {
    User {
        text: String,
        photos: Vec<Media>,
    },
    Assistant(String),
    /// What the model answered in this same turn, as it came: some require it back untouched.
    Raw(Vec<Value>),
    Results(Vec<ToolResult>),
}

#[derive(Debug, Clone)]
pub struct ToolResult {
    pub call_id: String,
    pub content: String,
}

#[derive(Debug, Clone, PartialEq)]
pub struct Call {
    pub id: String,
    pub name: String,
    pub arguments: Value,
}

pub struct Tool {
    pub name: &'static str,
    pub description: &'static str,
    pub parameters: Value,
}

#[derive(Debug, Default, Clone, Copy, PartialEq, Eq)]
pub struct Usage {
    /// Without those read from the cache.
    pub input: i64,
    pub cached: i64,
    pub output: i64,
}

impl Usage {
    /// In millionths of a dollar, rounded up.
    pub fn cost(self, p: ModelPrice) -> i64 {
        let total = [(self.input, p.input), (self.cached, p.cached), (self.output, p.output)]
            .into_iter()
            .map(|(tokens, price)| i128::from(tokens.max(0)) * i128::from(price))
            .sum::<i128>();
        i64::try_from((total + 999_999) / 1_000_000).unwrap_or(i64::MAX)
    }
}

#[derive(Debug)]
pub struct Reply {
    pub text: String,
    pub calls: Vec<Call>,
    pub raw: Vec<Value>,
    pub usage: Usage,
    /// Its rules did not let it answer.
    pub refused: bool,
}

#[derive(Debug)]
pub struct Transcript {
    pub text: String,
    /// What the provider counted, if it says so.
    pub seconds: Option<i64>,
}

/// The adapter is blocking and is called outside the async request threads.
pub trait LanguageModel {
    fn ask(
        &self,
        endpoint: &Endpoint,
        system: &str,
        items: &[Item],
        tools: &[Tool],
    ) -> AppResult<Reply>;
    fn transcribe(&self, endpoint: &Endpoint, audio: &Media) -> AppResult<Transcript>;
}
