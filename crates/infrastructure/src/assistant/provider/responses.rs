use super::*;

pub(super) fn responses_body(e: &Endpoint, system: &str, items: &[Item], tools: &[Tool]) -> Value {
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

pub(super) fn read_responses(v: &Value) -> Option<Reply> {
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
