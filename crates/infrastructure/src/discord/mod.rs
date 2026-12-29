//! The assistant through a Discord bot.

mod api;
mod chat;
mod gateway;
mod view;

pub use gateway::watch;

use crate::Hub;
use crate::chats::{Identity, Service, links};
use crate::error::ApiResult;
use api::Api;

/// Whose token it is, if Discord recognizes it.
pub async fn identify(base: String, token: String) -> ApiResult<Identity> {
    Api::new(base, token).application().await
}

/// The bot, if it has a token that can be read.
async fn bot(h: &Hub) -> ApiResult<Option<Api>> {
    let found = links::token(h, Service::Discord).await?;
    Ok(found.map(|(base, token)| Api::new(base, token)))
}
