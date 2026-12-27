use super::*;

pub(super) fn messages_body(e: &Endpoint, system: &str, items: &[Item], tools: &[Tool]) -> Value {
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

pub(super) fn read_messages(v: &Value) -> Option<Reply> {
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
