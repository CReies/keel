use super::model::{Endpoint, Wire};
use jiff::civil::Date;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "banker/")]
pub enum Provider {
    /// The Responses API.
    Openai,
    Anthropic,
    /// Any other that speaks like Chat Completions.
    Compatible,
}

impl Provider {
    pub fn code(self) -> &'static str {
        match self {
            Self::Openai => "openai",
            Self::Anthropic => "anthropic",
            Self::Compatible => "compatible",
        }
    }

    pub fn from_code(code: &str) -> Option<Self> {
        [Self::Openai, Self::Anthropic, Self::Compatible].into_iter().find(|p| p.code() == code)
    }

    pub fn wire(self) -> Wire {
        match self {
            Self::Openai => Wire::Responses,
            Self::Anthropic => Wire::Messages,
            Self::Compatible => Wire::Chat,
        }
    }
}

/// Prices in millionths of a dollar: per million tokens, and per minute of voice.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "banker/")]
pub struct ModelPrice {
    pub input: i64,
    pub cached: i64,
    pub output: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "banker/")]
pub struct KnownModel {
    pub provider: Provider,
    pub url: &'static str,
    pub model: &'static str,
    pub price: ModelPrice,
}

pub const OPENAI_URL: &str = "https://api.openai.com/v1";
pub const ANTHROPIC_URL: &str = "https://api.anthropic.com/v1";
/// Published on December 24, 2026. The user can correct them.
const fn known(
    provider: Provider,
    url: &'static str,
    model: &'static str,
    price: (i64, i64, i64),
) -> KnownModel {
    let price = ModelPrice { input: price.0, cached: price.1, output: price.2 };
    KnownModel { provider, url, model, price }
}
pub static MODELS: [KnownModel; 4] = [
    known(Provider::Openai, OPENAI_URL, "gpt-6-luna", (100_000, 10_000, 500_000)),
    known(Provider::Anthropic, ANTHROPIC_URL, "claude-opus-5-6", (4_000_000, 200_000, 20_000_000)),
    known(
        Provider::Anthropic,
        ANTHROPIC_URL,
        "claude-sonnet-5-6",
        (2_000_000, 100_000, 10_000_000),
    ),
    // Without a published price for what it reads from its cache, it counts as new.
    known(Provider::Anthropic, ANTHROPIC_URL, "claude-haiku-5-5", (100_000, 100_000, 500_000)),
];

/// Where the keys may be sent. The administrator adds others with KEEL_PROVIDERS,
/// and those of the network in the settings.
pub const ALLOWED: [&str; 9] = [
    "https://api.openai.com",
    "https://api.anthropic.com",
    "https://openrouter.ai",
    "https://api.deepseek.com",
    "https://dashscope-intl.aliyuncs.com",
    "https://api.moonshot.ai",
    "https://api.mistral.ai",
    "https://api.groq.com",
    "https://generativelanguage.googleapis.com",
];

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "banker/")]
pub struct AssistantStatus {
    /// Empty until it is set up.
    pub settings: Option<AssistantSettings>,
    /// It has a key and can read it.
    pub ready: bool,
    pub listens: bool,
    /// Of this month, in millionths of a dollar.
    pub spent: i64,
    /// It reached the limit and the user has not chosen to go on.
    pub stopped: bool,
    pub models: &'static [KnownModel],
    pub allowed: Vec<String>,
    /// Those of them that are in this network: they need no key and nothing goes out.
    pub local: Vec<String>,
}

/// The models of this network that the administrator lets everyone use.
#[derive(Debug, Serialize, Deserialize, TS)]
#[ts(export, export_to = "banker/")]
pub struct LocalServices {
    pub urls: Vec<String>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "banker/")]
pub struct AssistantSettings {
    pub provider: Provider,
    pub url: String,
    pub model: String,
    /// Never the key itself.
    pub key: KeyState,
    pub reads_images: bool,
    pub price: ModelPrice,
    pub voice: Option<VoiceSettings>,
    pub monthly_limit: i64,
    pub unlocked: bool,
    pub keep_days: Option<u32>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "banker/")]
pub struct VoiceSettings {
    pub url: String,
    pub model: String,
    /// `missing` if it uses the one of the model.
    pub key: KeyState,
    pub price: i64,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "banker/")]
pub enum KeyState {
    Missing,
    Saved,
    /// It was encrypted in another installation: it has to be written again.
    Unreadable,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "banker/")]
pub struct AssistantInput {
    pub provider: Provider,
    pub url: String,
    pub model: String,
    /// Without it, the one already saved stays.
    #[ts(optional)]
    pub key: Option<String>,
    pub reads_images: bool,
    pub price: ModelPrice,
    pub voice: Option<VoiceInput>,
    pub monthly_limit: i64,
    pub keep_days: Option<u32>,
    /// What is written, photographed or said goes out to the provider.
    pub accepted: bool,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "banker/")]
pub struct VoiceInput {
    pub url: String,
    pub model: String,
    /// Without it, the one already saved stays. Empty: the one of the model.
    #[ts(optional)]
    pub key: Option<String>,
    pub price: i64,
}

/// Everything a turn needs, with the keys already open.
#[derive(Clone)]
pub struct Active {
    pub endpoint: Endpoint,
    pub reads_images: bool,
    pub price: ModelPrice,
    pub voice: Option<(Endpoint, i64)>,
}

pub fn month_of(date: Date) -> String {
    date.strftime("%Y-%m").to_string()
}
