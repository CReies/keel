use super::*;

pub(super) fn chat_body(e: &Endpoint, system: &str, items: &[Item], tools: &[Tool]) -> Value {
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

pub(super) fn read_chat(mut v: Value) -> Option<Reply> {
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
