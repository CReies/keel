//! The languages the providers speak. The rest of the assistant does not know which one is in use.

use super::settings::ModelPrice;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::outgoing;
use base64::{Engine, engine::general_purpose::STANDARD};
use serde_json::{Value, json};
use std::sync::LazyLock;
use std::time::Duration;

static AGENT: LazyLock<ureq::Agent> =
    LazyLock::new(|| outgoing::private_agent(Duration::from_secs(120)));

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
    pub key: String,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Media {
    pub mime: &'static str,
    pub bytes: Vec<u8>,
}

impl Media {
    /// By its first bytes: what the browser or Discord say it is does not count.
    pub fn image(bytes: Vec<u8>) -> Option<Self> {
        let mime = match bytes.as_slice() {
            [0xFF, 0xD8, 0xFF, ..] => "image/jpeg",
            [0x89, b'P', b'N', b'G', ..] => "image/png",
            [b'R', b'I', b'F', b'F', _, _, _, _, b'W', b'E', b'B', b'P', ..] => "image/webp",
            _ => return None,
        };
        Some(Self { mime, bytes })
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

    fn extension(&self) -> &'static str {
        match self.mime {
            "audio/ogg" => "ogg",
            "audio/webm" => "webm",
            "audio/mp4" => "m4a",
            "audio/wav" => "wav",
            _ => "mp3",
        }
    }

    fn base64(&self) -> String {
        STANDARD.encode(&self.bytes)
    }

    fn data_url(&self) -> String {
        format!("data:{};base64,{}", self.mime, self.base64())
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

/// Asks the model. It blocks: it has to run outside the threads of the server.
pub fn ask(e: &Endpoint, system: &str, items: &[Item], tools: &[Tool]) -> ApiResult<Reply> {
    let (path, body) = match e.wire {
        Wire::Responses => ("responses", responses_body(e, system, items, tools)),
        Wire::Chat => ("chat/completions", chat_body(e, system, items, tools)),
        Wire::Messages => ("messages", messages_body(e, system, items, tools)),
    };
    let v = send(e, || {
        let request = authorize(AGENT.post(format!("{}/{path}", e.url)), e);
        request.send_json(&body)
    })?;
    match e.wire {
        Wire::Responses => read_responses(&v),
        Wire::Chat => read_chat(v),
        Wire::Messages => read_messages(&v),
    }
    .ok_or_else(|| {
        tracing::warn!("the assistant's provider answered something unexpected");
        unavailable()
    })
}

type Request = ureq::RequestBuilder<ureq::typestate::WithBody>;

fn authorize(r: Request, e: &Endpoint) -> Request {
    if e.wire == Wire::Messages {
        r.header("x-api-key", &e.key).header("anthropic-version", "2026-10-21")
    } else {
        r.header("authorization", format!("Bearer {}", e.key))
    }
}

fn unavailable() -> ApiError {
    ApiError::Invalid(ErrorCode::AssistantUnavailable)
}

/// Tries once more if the provider was busy. The log says what failed, never what was sent.
fn send(
    e: &Endpoint,
    request: impl Fn() -> Result<ureq::http::Response<ureq::Body>, ureq::Error>,
) -> ApiResult<Value> {
    let mut last_try = false;
    loop {
        let mut r = request().map_err(|x| {
            tracing::warn!(error = %x, "the assistant's provider did not answer");
            unavailable()
        })?;
        let status = r.status().as_u16();
        if !last_try && (status == 429 || status >= 500) {
            last_try = true;
            std::thread::sleep(Duration::from_secs(1));
            continue;
        }
        let v: Result<Value, _> = r.body_mut().with_config().limit(8 * 1024 * 1024).read_json();
        if (200..300).contains(&status) {
            return v.map_err(|_| unavailable());
        }
        let kind = v.ok().and_then(|v| {
            let e = &v["error"];
            e["code"]
                .as_str()
                .or(e["type"].as_str())
                .map(|t| t.chars().take(60).collect::<String>())
        });
        tracing::warn!(status, kind, model = %e.model, "the assistant's provider rejected the request");
        return Err(match status {
            401 | 403 => ApiError::Invalid(ErrorCode::AssistantKeyRejected),
            402 => ApiError::Invalid(ErrorCode::AssistantNoCredit),
            429 if kind.as_deref() == Some("insufficient_quota") => {
                ApiError::Invalid(ErrorCode::AssistantNoCredit)
            }
            404 => ApiError::Invalid(ErrorCode::AssistantModelNotFound),
            _ => unavailable(),
        });
    }
}

fn count(v: &Value) -> i64 {
    v.as_i64().unwrap_or(0).max(0)
}

/// The arguments travel as text. If they are not JSON, the tool will say what is missing.
fn arguments(v: &Value) -> Value {
    v.as_str().and_then(|t| serde_json::from_str(t).ok()).unwrap_or(Value::Null)
}

fn responses_body(e: &Endpoint, system: &str, items: &[Item], tools: &[Tool]) -> Value {
    let mut input = vec![];
    for i in items {
        match i {
            Item::User { text, photos } => {
                let mut content = vec![json!({ "type": "input_text", "text": text })];
                content.extend(
                    photos.iter().map(|p| json!({ "type": "input_image", "image_url": p.data_url() })),
                );
                input.push(json!({ "role": "user", "content": content }));
            }
            Item::Assistant(text) => input.push(json!({ "role": "assistant", "content": text })),
            Item::Raw(raw) => input.extend(raw.iter().cloned()),
            Item::Results(list) => input.extend(list.iter().map(|r| {
                json!({ "type": "function_call_output", "call_id": r.call_id, "output": r.content })
            })),
        }
    }
    let tools: Vec<_> = tools
        .iter()
        .map(|t| {
            json!({ "type": "function", "name": t.name, "description": t.description,
                "parameters": t.parameters, "strict": false })
        })
        .collect();
    let mut body = json!({ "model": e.model, "instructions": system, "input": input,
        "tools": tools, "store": false, "max_output_tokens": 8000 });
    // Older models without reasoning reject it.
    if e.model.starts_with("gpt-6") {
        body["reasoning"] = json!({ "effort": "low" });
    }
    body
}

fn read_responses(v: &Value) -> Option<Reply> {
    let raw = v["output"].as_array()?.clone();
    let (mut text, mut calls, mut refused) = (String::new(), vec![], false);
    for i in &raw {
        match i["type"].as_str() {
            Some("function_call") => calls.push(Call {
                id: i["call_id"].as_str()?.to_owned(),
                name: i["name"].as_str()?.to_owned(),
                arguments: arguments(&i["arguments"]),
            }),
            Some("message") => {
                for part in i["content"].as_array()? {
                    text.push_str(part["text"].as_str().unwrap_or(""));
                    refused |= part["type"] == "refusal";
                }
            }
            _ => {}
        }
    }
    let u = &v["usage"];
    let cached = count(&u["input_tokens_details"]["cached_tokens"]);
    let input = count(&u["input_tokens"]) - cached;
    let usage = Usage { input, cached, output: count(&u["output_tokens"]) };
    Some(Reply { text, calls, raw, usage, refused })
}

fn chat_body(e: &Endpoint, system: &str, items: &[Item], tools: &[Tool]) -> Value {
    let mut messages = vec![json!({ "role": "system", "content": system })];
    for i in items {
        match i {
            Item::User { text, photos } if photos.is_empty() => {
                messages.push(json!({ "role": "user", "content": text }));
            }
            Item::User { text, photos } => {
                let mut content = vec![json!({ "type": "text", "text": text })];
                content.extend(
                    photos.iter().map(
                        |p| json!({ "type": "image_url", "image_url": { "url": p.data_url() } }),
                    ),
                );
                messages.push(json!({ "role": "user", "content": content }));
            }
            Item::Assistant(text) => messages.push(json!({ "role": "assistant", "content": text })),
            Item::Raw(raw) => messages.extend(raw.iter().cloned()),
            Item::Results(list) => messages.extend(list.iter().map(
                |r| json!({ "role": "tool", "tool_call_id": r.call_id, "content": r.content }),
            )),
        }
    }
    let tools: Vec<_> = tools
        .iter()
        .map(|t| {
            json!({ "type": "function", "function":
                { "name": t.name, "description": t.description, "parameters": t.parameters } })
        })
        .collect();
    json!({ "model": e.model, "messages": messages, "tools": tools })
}

fn read_chat(mut v: Value) -> Option<Reply> {
    let message = v["choices"].get_mut(0)?["message"].take();
    let calls = message["tool_calls"]
        .as_array()
        .into_iter()
        .flatten()
        .map(|c| {
            Some(Call {
                id: c["id"].as_str()?.to_owned(),
                name: c["function"]["name"].as_str()?.to_owned(),
                arguments: arguments(&c["function"]["arguments"]),
            })
        })
        .collect::<Option<_>>()?;
    let u = &v["usage"];
    let cached = count(&u["prompt_tokens_details"]["cached_tokens"]);
    let input = count(&u["prompt_tokens"]) - cached;
    Some(Reply {
        text: message["content"].as_str().unwrap_or("").to_owned(),
        calls,
        refused: message["refusal"].is_string(),
        raw: vec![message],
        usage: Usage { input, cached, output: count(&u["completion_tokens"]) },
    })
}

fn messages_body(e: &Endpoint, system: &str, items: &[Item], tools: &[Tool]) -> Value {
    let messages: Vec<_> = items
        .iter()
        .map(|i| match i {
            Item::User { text, photos } => {
                let mut content: Vec<_> = photos
                    .iter()
                    .map(|p| {
                        json!({ "type": "image", "source":
                            { "type": "base64", "media_type": p.mime, "data": p.base64() } })
                    })
                    .collect();
                content.push(json!({ "type": "text", "text": text }));
                json!({ "role": "user", "content": content })
            }
            Item::Assistant(text) => json!({ "role": "assistant", "content": text }),
            Item::Raw(raw) => json!({ "role": "assistant", "content": raw }),
            Item::Results(list) => {
                let content: Vec<_> = list
                    .iter()
                    .map(|r| {
                        json!({ "type": "tool_result", "tool_use_id": r.call_id, "content": r.content })
                    })
                    .collect();
                json!({ "role": "user", "content": content })
            }
        })
        .collect();
    let tools: Vec<_> = tools
        .iter()
        .map(|t| {
            json!({ "name": t.name, "description": t.description, "input_schema": t.parameters })
        })
        .collect();
    let mut body = json!({ "model": e.model, "max_tokens": 16000, "system": system,
        "messages": messages, "tools": tools });
    // The previous generation does not know it.
    if !e.model.contains("-4-") {
        body["output_config"] = json!({ "effort": "low" });
    }
    body
}

fn read_messages(v: &Value) -> Option<Reply> {
    let raw = v["content"].as_array()?.clone();
    let (mut text, mut calls) = (String::new(), vec![]);
    let stop = v["stop_reason"].as_str().unwrap_or("");
    for b in &raw {
        match b["type"].as_str() {
            Some("text") => text.push_str(b["text"].as_str().unwrap_or("")),
            // With any other reason, the call may be cut short.
            Some("tool_use") if stop == "tool_use" => calls.push(Call {
                id: b["id"].as_str()?.to_owned(),
                name: b["name"].as_str()?.to_owned(),
                arguments: b["input"].clone(),
            }),
            _ => {}
        }
    }
    let u = &v["usage"];
    let usage = Usage {
        // Writing to the cache costs a little more; Keel does not ask for it.
        input: count(&u["input_tokens"]) + count(&u["cache_creation_input_tokens"]),
        cached: count(&u["cache_read_input_tokens"]),
        output: count(&u["output_tokens"]),
    };
    Some(Reply { text, calls, raw, usage, refused: stop == "refusal" })
}

#[derive(Debug)]
pub struct Transcript {
    pub text: String,
    /// What the provider counted, if it says so.
    pub seconds: Option<i64>,
}

/// Turns a recording into text.
pub fn transcribe(e: &Endpoint, audio: &Media) -> ApiResult<Transcript> {
    let mut mark = [0_u8; 16];
    getrandom::fill(&mut mark).map_err(|x| ApiError::Internal(x.to_string()))?;
    let mark = format!("keel{}", hex::encode(mark));
    let mut body = format!(
        "--{mark}\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n{}\r\n\
         --{mark}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.{}\"\r\n\
         Content-Type: {}\r\n\r\n",
        e.model,
        audio.extension(),
        audio.mime
    )
    .into_bytes();
    body.extend_from_slice(&audio.bytes);
    body.extend_from_slice(format!("\r\n--{mark}--\r\n").as_bytes());
    let v = send(e, || {
        authorize(AGENT.post(format!("{}/audio/transcriptions", e.url)), e)
            .header("content-type", format!("multipart/form-data; boundary={mark}"))
            .send(&body)
    })?;
    Ok(Transcript {
        text: v["text"].as_str().ok_or_else(unavailable)?.trim().to_owned(),
        seconds: v["usage"]["seconds"].as_number().and_then(|n| {
            // Whole seconds, rounded up.
            let n = n.to_string();
            let (whole, fraction) = n.split_once('.').unwrap_or((&n, ""));
            let extra = i64::from(fraction.bytes().any(|b| b != b'0'));
            whole.parse::<i64>().ok().map(|s| s + extra)
        }),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn endpoint(wire: Wire, model: &str) -> Endpoint {
        Endpoint {
            wire,
            url: "https://example.com/v1".into(),
            model: model.into(),
            key: "k".into(),
        }
    }

    fn conversation() -> Vec<Item> {
        let photo = Media::image(vec![0xFF, 0xD8, 0xFF, 0]).unwrap();
        let result = ToolResult { call_id: "c1".into(), content: "{}".into() };
        vec![
            Item::User { text: "Hi".into(), photos: vec![photo] },
            Item::Raw(vec![json!({ "own": true })]),
            Item::Results(vec![result]),
            Item::Assistant("Done".into()),
            Item::User { text: "More".into(), photos: vec![] },
        ]
    }

    #[test]
    fn each_language_gets_the_same_conversation() {
        let tools = [Tool { name: "t", description: "d", parameters: json!({ "type": "object" }) }];
        let r =
            responses_body(&endpoint(Wire::Responses, "gpt-6-luna"), "S", &conversation(), &tools);
        assert_eq!(r["store"], false);
        assert_eq!(r["reasoning"]["effort"], "low");
        assert_eq!(r["input"][0]["content"][1]["image_url"], "data:image/jpeg;base64,/9j/AA==");
        assert_eq!(r["input"][1], json!({ "own": true }));
        assert_eq!(r["input"][2]["type"], "function_call_output");
        assert_eq!(r["input"].as_array().unwrap().len(), 5);

        let c = chat_body(&endpoint(Wire::Chat, "other"), "S", &conversation(), &tools);
        assert_eq!(c["messages"][0], json!({ "role": "system", "content": "S" }));
        assert_eq!(c["messages"][3]["tool_call_id"], "c1");
        assert_eq!(c["messages"][5]["content"], "More");
        assert_eq!(c["tools"][0]["function"]["name"], "t");

        let m = messages_body(
            &endpoint(Wire::Messages, "claude-opus-5-6"),
            "S",
            &conversation(),
            &tools,
        );
        assert_eq!(m["messages"][0]["content"][0]["source"]["data"], "/9j/AA==");
        assert_eq!(m["messages"][1]["content"], json!([{ "own": true }]));
        assert_eq!(m["messages"][2]["content"][0]["tool_use_id"], "c1");
        assert_eq!(m["output_config"]["effort"], "low");
        let old = messages_body(&endpoint(Wire::Messages, "claude-haiku-4-5"), "S", &[], &tools);
        assert_eq!(old["output_config"], Value::Null);
    }

    #[test]
    fn reads_the_same_from_every_language() {
        let call = Call { id: "c1".into(), name: "t".into(), arguments: json!({ "a": 1 }) };
        let usage = Usage { input: 90, cached: 10, output: 5 };
        let r = read_responses(&json!({
            "output": [
                { "type": "reasoning", "encrypted_content": "x" },
                { "type": "function_call", "call_id": "c1", "name": "t", "arguments": "{\"a\":1}" },
                { "type": "message", "content": [{ "type": "output_text", "text": "Hi" }] }
            ],
            "usage": { "input_tokens": 100, "input_tokens_details": { "cached_tokens": 10 }, "output_tokens": 5 }
        }))
        .unwrap();
        let c = read_chat(json!({
            "choices": [{ "message": { "role": "assistant", "content": "Hi", "tool_calls": [
                { "id": "c1", "type": "function", "function": { "name": "t", "arguments": "{\"a\":1}" } }] } }],
            "usage": { "prompt_tokens": 100, "prompt_tokens_details": { "cached_tokens": 10 }, "completion_tokens": 5 }
        }))
        .unwrap();
        let mut answer = json!({
            "stop_reason": "tool_use",
            "content": [
                { "type": "thinking", "thinking": "", "signature": "x" },
                { "type": "text", "text": "Hi" },
                { "type": "tool_use", "id": "c1", "name": "t", "input": { "a": 1 } }
            ],
            "usage": { "input_tokens": 90, "cache_read_input_tokens": 10, "output_tokens": 5 }
        });
        let m = read_messages(&answer).unwrap();
        for reply in [&r, &c, &m] {
            assert_eq!((&reply.text[..], reply.usage), ("Hi", usage));
            assert_eq!(reply.calls, std::slice::from_ref(&call));
        }
        assert_eq!((r.raw.len(), c.raw.len(), m.raw.len()), (3, 1, 3));
        // A call cut short is not run.
        answer["stop_reason"] = "max_tokens".into();
        assert!(read_messages(&answer).unwrap().calls.is_empty());
        assert!(read_responses(&json!({})).is_none() && read_chat(json!({})).is_none());
    }

    #[test]
    fn the_cost_is_rounded_up_and_never_free() {
        let p = ModelPrice { input: 100_000, cached: 10_000, output: 500_000 };
        assert_eq!(Usage { input: 1, cached: 0, output: 0 }.cost(p), 1);
        assert_eq!(
            Usage { input: 1_000_000, cached: 1_000_000, output: 1_000_000 }.cost(p),
            610_000
        );
        assert_eq!(Usage::default().cost(p), 0);
    }

    #[test]
    fn a_file_is_what_its_bytes_say() {
        assert_eq!(Media::audio(b"OggS....".to_vec()).unwrap().extension(), "ogg");
        assert_eq!(Media::audio(b"\0\0\0\x18ftypM4A ".to_vec()).unwrap().extension(), "m4a");
        assert!(Media::image(b"<svg onload=x>".to_vec()).is_none());
        assert!(Media::image(vec![]).is_none() && Media::audio(b"MZ".to_vec()).is_none());
    }
}
