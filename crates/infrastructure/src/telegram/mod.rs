//! The assistant through a Telegram bot.

mod api;
mod buttons;
mod chat;
mod poll;
mod view;

pub use poll::watch;

use crate::Hub;
use crate::chats::{Identity, Service, links};
use crate::error::ApiResult;
use api::Api;

/// Whose token it is, if Telegram recognizes it.
pub async fn identify(base: String, token: String) -> ApiResult<Identity> {
    let api = Api::new(base, token);
    let bot = api.me().await?;
    // If its messages were being sent somewhere else, they come here from now on.
    api.stop_webhook().await?;
    Ok(bot)
}

/// The bot, if it has a token that can be read.
async fn bot(h: &Hub) -> ApiResult<Option<Api>> {
    let found = links::token(h, Service::Telegram).await?;
    Ok(found.map(|(base, token)| Api::new(base, token)))
}
