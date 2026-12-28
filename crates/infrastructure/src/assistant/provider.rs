//! The languages the providers speak. The rest of the assistant does not know which one is in use.

use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::outgoing;
use base64::{Engine, engine::general_purpose::STANDARD};
pub use keel_application::assistant::model::*;
#[cfg(test)]
use keel_application::assistant::settings::ModelPrice;
use keel_application::error::AppResult;
use serde_json::{Value, json};
use std::sync::LazyLock;
use std::time::Duration;

static AGENT: LazyLock<ureq::Agent> =
    LazyLock::new(|| outgoing::private_agent(Duration::from_secs(120)));
/// For a model in this network: without a graphics card it may take minutes.
static PATIENT: LazyLock<ureq::Agent> =
    LazyLock::new(|| outgoing::private_agent(Duration::from_secs(600)));

fn agent(e: &Endpoint) -> &'static ureq::Agent {
    if e.local { &PATIENT } else { &AGENT }
}

mod chat;
mod messages;
mod responses;
use chat::{chat_body, read_chat};
use messages::{messages_body, read_messages};
use responses::{read_responses, responses_body};

pub struct Remote;

impl LanguageModel for Remote {
    fn ask(
        &self,
        endpoint: &Endpoint,
        system: &str,
        items: &[Item],
        tools: &[Tool],
    ) -> AppResult<Reply> {
        ask(endpoint, system, items, tools).map_err(Into::into)
    }
    fn transcribe(&self, endpoint: &Endpoint, audio: &Media) -> AppResult<Transcript> {
        transcribe(endpoint, audio).map_err(Into::into)
    }
}

trait Encoded {
    fn base64(&self) -> String;
    fn data_url(&self) -> String;
}

impl Encoded for Media {
    fn base64(&self) -> String {
        STANDARD.encode(&self.bytes)
    }

    fn data_url(&self) -> String {
        format!("data:{};base64,{}", self.mime, self.base64())
    }
}

/// Asks the model. It blocks: it has to run outside the threads of the server.
pub fn ask(e: &Endpoint, system: &str, items: &[Item], tools: &[Tool]) -> ApiResult<Reply> {
    let (path, body) = match e.wire {
        Wire::Responses => ("responses", responses_body(e, system, items, tools)),
        Wire::Chat => ("chat/completions", chat_body(e, system, items, tools)),
        Wire::Messages => ("messages", messages_body(e, system, items, tools)),
    };
    let v = send(e, || {
        let request = authorize(agent(e).post(format!("{}/{path}", e.url)), e);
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
    if e.key.is_empty() {
        r
    } else if e.wire == Wire::Messages {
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
        authorize(agent(e).post(format!("{}/audio/transcriptions", e.url)), e)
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
            local: false,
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
