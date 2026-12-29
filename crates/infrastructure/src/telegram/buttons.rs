//! What the buttons of a proposal do.

use super::api::Api;
use super::chat::{HERE, person, private_chat, spoken};
use super::view;
use crate::Hub;
use crate::chats::explain::{code_of, explain};
use crate::chats::{links, talk};
use crate::error::{ApiError, ApiResult};
use keel_application::chats;
use serde_json::{Value, json};

pub async fn on_button(h: &Hub, api: &Api, q: &Value) {
    let Some(id) = q["id"].as_str() else { return };
    let notice = match press(h, api, q).await {
        Ok(notice) => notice,
        Err(x) => {
            if let ApiError::Internal(detail) = &x {
                tracing::error!(%detail, "a Telegram button could not be answered");
            }
            Some(explain(spoken(&q["from"]), code_of(&x)))
        }
    };
    // Until it is answered, the button seems to be waiting.
    let mut body = json!({ "callback_query_id": id });
    if let Some(notice) = notice {
        body["text"] = notice.into();
        body["show_alert"] = true.into();
    }
    if api.call("answerCallbackQuery", body).await.is_err() {
        tracing::warn!("the answer to a button did not reach Telegram");
    }
}

/// What has to be told apart from how the message ends up, if anything.
async fn press(h: &Hub, api: &Api, q: &Value) -> ApiResult<Option<&'static str>> {
    let (Some(chat), Some(account)) = (private_chat(&q["message"]["chat"]), person(&q["from"]))
    else {
        return Ok(Some(spoken(&q["from"]).say(talk::PRIVATE)));
    };
    // The proposal is looked for only among those of this person.
    let Some(e) = links::owner_of(h, HERE, &account).await? else {
        return Ok(Some(spoken(&q["from"]).say(talk::PRIVATE)));
    };
    let data = q["data"].as_str().unwrap_or_default();
    if data == talk::UNLOCK {
        talk::go_on(&e).await?;
        return Ok(Some(links::language_of(&e).await.say(talk::GO_ON)));
    }
    let (action, id) = chats::proposal_action(data)?;
    let state = e.clone();
    let mut card =
        e.db.write(move |c| {
            let (book, p) = talk::press(c, &state, &action, &id)?;
            Ok(view::card(&book, &p))
        })
        .await?;
    // The message of the button is redrawn with what happened.
    card["chat_id"] = chat.into();
    card["message_id"] = q["message"]["message_id"].clone();
    if api.call("editMessageText", card).await.is_err() {
        tracing::warn!("a proposal could not be redrawn in Telegram");
    }
    Ok(None)
}
